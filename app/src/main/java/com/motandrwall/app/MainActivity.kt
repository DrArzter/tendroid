package com.motandrwall.app

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.motandrwall.app.tendies.ImportedTendies
import com.motandrwall.app.tendies.TendiesImporter
import com.motandrwall.app.tendies.TendiesPackageAnalyzer
import com.motandrwall.app.tendies.TendiesSelectionStore
import com.motandrwall.app.tendies.scene.TendiesScene
import com.motandrwall.app.tendies.scene.TendiesSceneLoader
import com.motandrwall.app.gallery.GalleryActivity
import com.motandrwall.app.wallpaper.TendiesWallpaperService
import com.motandrwall.app.ui.ButtonStyle
import com.motandrwall.app.ui.InstrumentUi
import com.motandrwall.app.ui.ScreenTab
import com.motandrwall.app.ui.StatusKind
import com.motandrwall.app.ui.StatusView
import com.motandrwall.app.ui.TendiesPreviewView
import com.motandrwall.app.update.GitHubRelease
import com.motandrwall.app.update.GitHubUpdateManager
import com.motandrwall.app.update.UpdateCheckResult
import java.io.FileInputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : Activity() {
    private val ui by lazy { InstrumentUi(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private val loadGeneration = AtomicInteger()
    private lateinit var wallpaperStatus: StatusView
    private lateinit var notice: TextView
    private lateinit var emptyPanel: View
    private lateinit var packageView: View
    private lateinit var importButton: Button
    private lateinit var setButton: Button
    private lateinit var emptyImportButton: Button
    private lateinit var preview: TendiesPreviewView
    private lateinit var imagesValue: TextView
    private lateinit var layersValue: TextView
    private lateinit var scenesValue: TextView
    private lateinit var statesValue: TextView
    private lateinit var detailRows: LinearLayout
    private lateinit var updateStatus: StatusView
    private lateinit var updateNote: TextView
    private lateinit var updateButton: Button
    private var busy = false
    private var shownPackage: ImportedTendies? = null
    private var availableUpdate: GitHubRelease? = null
    private val updateManager by lazy { GitHubUpdateManager(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildContent())
        val incomingPackage = intent?.data
        if (incomingPackage != null) importUri(incomingPackage) else loadSelectedPackage()
        checkForUpdates()
    }

    override fun onRestart() {
        super.onRestart()
        if (busy) return
        // The gallery can select another package while this screen is behind it.
        val selected = TendiesSelectionStore(this).selectedFile()
        if (selected != null && selected != shownPackage?.file) loadSelectedPackage()
    }

    override fun onDestroy() {
        loadGeneration.incrementAndGet()
        updateManager.close()
        worker.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Kept for the framework file picker without an AndroidX dependency")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_TENDIES && resultCode == RESULT_OK) {
            data?.data?.let(::importUri)
        }
    }

    private fun pickTendies() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(picker, REQUEST_TENDIES)
    }

    private fun importUri(uri: Uri) {
        val generation = loadGeneration.incrementAndGet()
        beginWork(R.string.status_inspecting)
        worker.execute {
            val result = runCatching {
                val input = contentResolver.openInputStream(uri)
                    ?: error("The selected document cannot be opened")
                val imported = TendiesImporter(filesDir.resolve("imports")).import(input)
                val scene = previewSceneLoader().load(imported.file)
                if (generation != loadGeneration.get()) {
                    scene.close()
                    return@runCatching null
                }
                TendiesSelectionStore(this).select(imported.file)
                imported to scene
            }
            runOnUiThread {
                if (generation != loadGeneration.get()) {
                    result.getOrNull()?.second?.close()
                    return@runOnUiThread
                }
                setBusy(false)
                result.fold(
                    onSuccess = { loaded ->
                        loaded?.let { (imported, scene) -> showImported(imported, scene) }
                    },
                    onFailure = {
                        Log.e(TAG, "Package import failed", it)
                        showFailure(R.string.import_failed, it)
                    },
                )
            }
        }
    }

    private fun loadSelectedPackage() {
        val generation = loadGeneration.incrementAndGet()
        beginWork(R.string.status_loading)
        worker.execute {
            val result = runCatching {
                val existing = TendiesSelectionStore(this).selectedFile()
                    ?: return@runCatching null
                val report = FileInputStream(existing).use(TendiesPackageAnalyzer::analyze)
                val imported = ImportedTendies(existing, existing.nameWithoutExtension, report)
                val scene = previewSceneLoader().load(imported.file)
                if (generation != loadGeneration.get()) {
                    scene.close()
                    return@runCatching null
                }
                imported to scene
            }
            runOnUiThread {
                if (generation != loadGeneration.get()) {
                    result.getOrNull()?.second?.close()
                    return@runOnUiThread
                }
                setBusy(false)
                result.fold(
                    onSuccess = { loaded ->
                        if (loaded == null) {
                            shownPackage = null
                            showSettledStatus()
                        } else {
                            val (imported, scene) = loaded
                            showImported(imported, scene)
                        }
                    },
                    onFailure = {
                        Log.e(TAG, "Selected package load failed", it)
                        showFailure(R.string.load_failed, it)
                    },
                )
            }
        }
    }

    private fun showImported(
        imported: ImportedTendies,
        scene: TendiesScene,
    ) {
        shownPackage = imported
        showReport(imported)
        showSettledStatus()
        preview.show(scene)
    }

    private fun previewSceneLoader() = TendiesSceneLoader(
        maxTextureEdge = PREVIEW_MAX_TEXTURE_EDGE,
        maxSceneBitmapBytes = PREVIEW_MAX_BITMAP_BYTES,
    )

    private fun showReport(imported: ImportedTendies) {
        val report = imported.report
        imagesValue.text = report.imageAssets.toString()
        layersValue.text = report.layers.toString()
        scenesValue.text = report.camlDocuments.toString()
        statesValue.text = report.states.joinToString().ifEmpty { getString(R.string.no_states) }
        detailRows.removeAllViews()
        if (report.animations.isNotEmpty()) {
            val names = ui.number(report.animations.joinToString("\n"), 13f)
            detailRows.addView(ui.row(getString(R.string.fact_animations), names))
            detailRows.addView(ui.rule())
        }
        detailRows.addView(ui.row(getString(R.string.fact_id), ui.number(imported.sha256.take(12), 13f)))
        report.warnings.forEach { warning ->
            detailRows.addView(ui.rule())
            detailRows.addView(ui.warningRow(warning))
        }
    }

    /** Puts the status back to what is on screen: the shown package, or none. */
    private fun showSettledStatus() {
        val shown = shownPackage
        when {
            shown == null -> wallpaperStatus.show(StatusKind.OFF, getString(R.string.status_empty))
            shown.report.isRenderable -> wallpaperStatus.show(StatusKind.OK, getString(R.string.status_ready))
            else -> wallpaperStatus.show(StatusKind.WARN, getString(R.string.status_limited))
        }
        emptyPanel.visibility = if (shown == null) View.VISIBLE else View.GONE
        packageView.visibility = if (shown == null) View.GONE else View.VISIBLE
    }

    private fun showFailure(message: Int, error: Throwable) {
        showSettledStatus()
        wallpaperStatus.show(StatusKind.ERR, getString(R.string.status_failed))
        notice.text = getString(message, error.message ?: error.javaClass.simpleName)
        notice.visibility = View.VISIBLE
    }

    private fun beginWork(message: Int) {
        notice.visibility = View.GONE
        wallpaperStatus.show(StatusKind.BUSY, getString(message))
        setBusy(true)
    }

    private fun setBusy(busy: Boolean) {
        this.busy = busy
        listOf(importButton, setButton, emptyImportButton).forEach { it.isEnabled = !busy }
        packageView.alpha = if (busy) 0.5f else 1f
    }

    private fun showUpdate(kind: StatusKind, status: Int, note: String? = null) {
        updateStatus.show(kind, getString(status))
        updateNote.text = note
        updateNote.visibility = if (note == null) View.GONE else View.VISIBLE
    }

    private fun checkForUpdates() {
        updateButton.isEnabled = false
        showUpdate(StatusKind.BUSY, R.string.update_checking)
        updateManager.check { result ->
            updateButton.isEnabled = true
            when (result) {
                UpdateCheckResult.Current -> {
                    availableUpdate = null
                    showUpdate(StatusKind.OK, R.string.update_current)
                    updateButton.text = getString(R.string.check_again)
                }
                is UpdateCheckResult.Available -> {
                    availableUpdate = result.release
                    showUpdate(StatusKind.NEW, R.string.update_available, result.release.title)
                    updateButton.text = getString(R.string.install_update)
                }
                is UpdateCheckResult.Unavailable -> {
                    availableUpdate = null
                    val note = getString(R.string.update_private_channel)
                        .takeIf { result.reason.contains("private", ignoreCase = true) }
                    showUpdate(StatusKind.OFF, R.string.update_unavailable, note)
                    updateButton.text = getString(R.string.check_again)
                }
            }
        }
    }

    private fun handleUpdateAction() {
        val release = availableUpdate
        if (release == null) {
            checkForUpdates()
            return
        }
        updateButton.isEnabled = false
        showUpdate(StatusKind.BUSY, R.string.update_downloading)
        updateManager.downloadAndInstall(release) { message ->
            updateButton.isEnabled = true
            showUpdate(StatusKind.NEW, R.string.update_available, message)
        }
    }

    private fun buildContent(): View {
        wallpaperStatus = ui.status()
        notice = ui.notice()
        importButton = ui.button(getString(R.string.choose_tendies), onClick = ::pickTendies)
        setButton = ui.button(getString(R.string.open_wallpaper_preview), ButtonStyle.PRIMARY, ::openWallpaperPicker)
        emptyImportButton = ui.button(getString(R.string.choose_tendies), ButtonStyle.PRIMARY, ::pickTendies)
        emptyPanel = ui.emptyPanel(R.drawable.ic_wallpaper, getString(R.string.no_package), emptyImportButton)
            .apply { visibility = View.GONE }
        updateStatus = ui.status()
        updateNote = ui.text("", 13f, R.color.text_2).apply {
            visibility = View.GONE
            setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(12))
        }
        updateButton = ui.button(getString(R.string.check_again), ButtonStyle.GHOST, ::handleUpdateAction)

        return ui.screen(ScreenTab.WALLPAPER, ::openGallery) {
            addView(ui.header(getString(R.string.tab_wallpaper), wallpaperStatus))
            addView(notice, ui.stacked(12))
            addView(emptyPanel, ui.stacked(16))
            addView(buildPackageView(), ui.stacked(16))
            addView(buildUpdatePanel(), ui.stacked(20))
        }
    }

    private fun buildPackageView(): View {
        preview = TendiesPreviewView(this).apply {
            setBackgroundColor(getColor(R.color.surface_2))
            contentDescription = getString(R.string.preview_description)
        }
        val facts = ui.column()
        fun fact(label: Int, large: Boolean): TextView {
            if (facts.childCount > 0) facts.addView(ui.rule())
            val value = if (large) ui.number("", 24f) else ui.text("", 14f)
            facts.addView(ui.fact(getString(label), value), LinearLayout.LayoutParams(-1, -2, 1f))
            return value
        }
        imagesValue = fact(R.string.fact_images, large = true)
        layersValue = fact(R.string.fact_layers, large = true)
        scenesValue = fact(R.string.fact_scenes, large = true)
        statesValue = fact(R.string.fact_states, large = false)

        val hero = ui.panel(LinearLayout.HORIZONTAL).apply {
            addView(preview, LinearLayout.LayoutParams(0, -2, 3f))
            addView(ui.verticalRule())
            addView(facts, LinearLayout.LayoutParams(0, -1, 2f))
        }
        val actions = ui.buttonPair(importButton, setButton)
        detailRows = ui.column()
        val details = ui.panel().apply {
            addView(ui.panelHead(getString(R.string.wallpaper_details)))
            addView(detailRows)
        }
        packageView = ui.column().apply {
            visibility = View.GONE
            addView(hero)
            addView(actions, ui.stacked(12))
            addView(details, ui.stacked(20))
        }
        return packageView
    }

    private fun buildUpdatePanel(): View = ui.panel().apply {
        addView(ui.panelHead(getString(R.string.updates), updateStatus))
        val installed = ui.number(getString(R.string.build_label, BuildConfig.VERSION_CODE), 13f)
        addView(ui.row(getString(R.string.fact_installed), installed, updateButton))
        addView(updateNote)
    }

    private fun openGallery() {
        startActivity(Intent(this, GalleryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    private fun openWallpaperPicker() {
        startActivity(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(this, TendiesWallpaperService::class.java),
            ),
        )
    }

    private companion object {
        const val REQUEST_TENDIES = 1001
        const val PREVIEW_MAX_TEXTURE_EDGE = 1024
        const val PREVIEW_MAX_BITMAP_BYTES = 128L * 1024 * 1024
        const val TAG = "Motandrwall"
    }
}

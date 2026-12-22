package com.motandrwall.app.gallery

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.motandrwall.app.BuildConfig
import com.motandrwall.app.R
import com.motandrwall.app.ui.ButtonStyle
import com.motandrwall.app.ui.FontWeight
import com.motandrwall.app.ui.InstrumentUi
import com.motandrwall.app.ui.ScreenTab
import com.motandrwall.app.ui.StatusKind
import com.motandrwall.app.ui.StatusView
import java.util.concurrent.Executors

class GalleryActivity : Activity() {
    private val ui by lazy { InstrumentUi(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private val previewWorker = Executors.newFixedThreadPool(3)
    private val repository by lazy { GalleryRepository(this) }
    private lateinit var status: StatusView
    private lateinit var notice: TextView
    private lateinit var count: TextView
    private lateinit var list: LinearLayout
    private lateinit var refreshButton: Button
    private var destroyed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildContent())
        loadCatalog()
    }

    override fun onDestroy() {
        destroyed = true
        worker.shutdownNow()
        previewWorker.shutdownNow()
        super.onDestroy()
    }

    private fun loadCatalog() {
        refreshButton.isEnabled = false
        notice.visibility = View.GONE
        status.show(StatusKind.BUSY, getString(R.string.gallery_loading))
        worker.execute {
            val result = runCatching(repository::fetchCatalog)
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                refreshButton.isEnabled = true
                status.visibility = View.GONE
                result.fold(
                    onSuccess = ::showCatalog,
                    onFailure = { showNotice(getString(R.string.gallery_unavailable, it.message ?: "")) },
                )
            }
        }
    }

    private fun showCatalog(wallpapers: List<GalleryWallpaper>) {
        list.removeAllViews()
        count.text = wallpapers.size.toString()
        if (wallpapers.isEmpty()) {
            list.addView(ui.emptyPanel(R.drawable.ic_gallery, getString(R.string.gallery_empty)), ui.stacked(16))
            return
        }
        wallpapers.take(MAX_VISIBLE_ITEMS).forEach { wallpaper ->
            val preview = addWallpaperCard(wallpaper)
            previewWorker.execute {
                val bitmap = runCatching { decodePreview(repository.fetchPreview(wallpaper)) }.getOrNull()
                runOnUiThread {
                    if (destroyed) bitmap?.recycle() else bitmap?.let(preview::setImageBitmap)
                }
            }
        }
    }

    private fun addWallpaperCard(wallpaper: GalleryWallpaper): ImageView {
        val preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(getColor(R.color.surface_2))
            contentDescription = wallpaper.previewAlt
        }
        val supported = BuildConfig.VERSION_CODE >= wallpaper.minTendroidBuild
        val install = ui.button(
            if (supported) getString(R.string.gallery_install) else
                getString(R.string.gallery_requires_build, wallpaper.minTendroidBuild),
        ).apply {
            isEnabled = supported
            setOnClickListener { installWallpaper(wallpaper, this) }
        }
        val details = (wallpaper.states + wallpaper.tags.take(4)).joinToString()
        val facts = ui.column().apply {
            minimumHeight = ui.dp(216)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14))
            addView(ui.text(wallpaper.title, 15f, weight = FontWeight.SEMIBOLD))
            addView(ui.text(getString(R.string.gallery_author, wallpaper.authorName), 12.5f, R.color.text_2), ui.stacked(3))
            addView(ui.number(wallpaper.license, 12f, R.color.text_2), ui.stacked(3))
            addView(ui.text(wallpaper.description, 13f), ui.stacked(8))
            addView(ui.text(details, 12.5f, R.color.text_2), ui.stacked(8))
            addView(Space(context), LinearLayout.LayoutParams(-1, 0, 1f))
            addView(install, ui.stacked(12))
        }
        val card = ui.panel(LinearLayout.HORIZONTAL).apply {
            addView(preview, LinearLayout.LayoutParams(ui.dp(104), -1))
            addView(ui.verticalRule())
            addView(facts, LinearLayout.LayoutParams(0, -2, 1f))
        }
        list.addView(card, ui.stacked(16))
        return preview
    }

    private fun installWallpaper(wallpaper: GalleryWallpaper, button: Button) {
        button.isEnabled = false
        notice.visibility = View.GONE
        status.show(StatusKind.BUSY, getString(R.string.gallery_installing, wallpaper.title))
        worker.execute {
            val result = runCatching { repository.install(wallpaper) }
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                status.visibility = View.GONE
                result.fold(
                    onSuccess = {
                        showNotice(getString(R.string.gallery_installed, wallpaper.title), StatusKind.OK)
                        button.text = getString(R.string.gallery_installed_button)
                    },
                    onFailure = {
                        showNotice(getString(R.string.gallery_install_failed, it.message ?: ""))
                        button.isEnabled = true
                    },
                )
            }
        }
    }

    private fun buildContent(): View {
        refreshButton = ui.button(getString(R.string.gallery_refresh), ButtonStyle.GHOST, ::loadCatalog)
        count = ui.number("", 16f, R.color.text_3)
        status = ui.status()
        notice = ui.notice()
        list = ui.column()
        val submit = ui.button(getString(R.string.gallery_submit)) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CONTRIBUTING_URL)))
        }
        return ui.screen(ScreenTab.GALLERY, ::showWallpaperTab) {
            addView(ui.header(getString(R.string.gallery_title), refreshButton, count))
            addView(status, ui.stacked(12))
            addView(notice, ui.stacked(12))
            addView(list)
            addView(submit, ui.stacked(16))
        }
    }

    private fun showWallpaperTab() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun showNotice(message: String, kind: StatusKind = StatusKind.ERR) {
        notice.text = message
        notice.setTextColor(getColor(kind.color))
        notice.visibility = View.VISIBLE
    }

    private fun decodePreview(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..MAX_PREVIEW_EDGE || bounds.outHeight !in 1..MAX_PREVIEW_EDGE) return null
        var sample = 1
        while (bounds.outWidth / sample > PREVIEW_TARGET_EDGE || bounds.outHeight / sample > PREVIEW_TARGET_EDGE) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val CONTRIBUTING_URL = "https://github.com/DrArzter/tendroid-gallery/blob/main/CONTRIBUTING.md"
        const val MAX_VISIBLE_ITEMS = 24
        const val MAX_PREVIEW_EDGE = 8_192
        const val PREVIEW_TARGET_EDGE = 512
    }
}

package com.motandrwall.app.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.motandrwall.app.BuildConfig
import com.motandrwall.app.R

enum class ButtonStyle { PRIMARY, SECONDARY, GHOST }

enum class FontWeight(val font: Int) {
    REGULAR(R.font.ibm_plex_sans_regular),
    MEDIUM(R.font.ibm_plex_sans_medium),
    SEMIBOLD(R.font.ibm_plex_sans_semibold),
}

enum class ScreenTab(val label: Int, val icon: Int) {
    WALLPAPER(R.string.tab_wallpaper, R.drawable.ic_wallpaper),
    GALLERY(R.string.gallery_title, R.drawable.ic_gallery),
}

/**
 * The parts every screen is built from, in Spawnpoint's Instrument style: ruled panels with square corners,
 * uppercase labels, Plex Mono for numbers. The accent marks only the primary action, links and the current tab.
 */
class InstrumentUi(private val activity: Activity) {
    private val density = activity.resources.displayMetrics.density
    private val fonts = HashMap<Int, Typeface>()

    fun dp(value: Int): Int = (value * density).toInt()

    /** Full-width layout parameters, [top] dp below the previous view. */
    fun stacked(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    fun text(
        value: String,
        size: Float,
        color: Int = R.color.text,
        weight: FontWeight = FontWeight.REGULAR,
    ) = styled(TextView(activity), value, size, color, weight.font)

    /** Counts, IDs and versions. */
    fun number(value: String, size: Float, color: Int = R.color.text) =
        styled(TextView(activity), value, size, color, R.font.ibm_plex_mono_regular)

    private fun label(value: String) = text(value, 11f, R.color.text_2, FontWeight.MEDIUM).apply {
        isAllCaps = true
        letterSpacing = 0.08f
    }

    private fun <T : TextView> styled(view: T, value: String, size: Float, color: Int, font: Int): T = view.apply {
        text = value
        textSize = size
        setTextColor(activity.getColor(color))
        typeface = fonts.getOrPut(font) { resources.getFont(font) }
    }

    fun status() = StatusView(activity).also { styled(it, "", 13.5f, R.color.text_2, FontWeight.MEDIUM.font) }

    fun button(value: String, style: ButtonStyle = ButtonStyle.SECONDARY, onClick: () -> Unit = {}): Button {
        val ink = when (style) {
            ButtonStyle.PRIMARY -> R.color.on_accent
            ButtonStyle.SECONDARY -> R.color.text
            ButtonStyle.GHOST -> R.color.accent_text
        }
        return styled(Button(activity), value, 14f, ink, FontWeight.MEDIUM.font).apply {
            isAllCaps = false
            stateListAnimator = null
            minHeight = dp(TOUCH_TARGET)
            minimumHeight = dp(TOUCH_TARGET)
            minWidth = 0
            minimumWidth = 0
            setTextColor(
                ColorStateList(
                    arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                    intArrayOf(activity.getColor(R.color.text_3), activity.getColor(ink)),
                ),
            )
            background = buttonBackground(style, activity.getColor(ink))
            setPadding(dp(if (style == ButtonStyle.GHOST) 8 else 12), 0, dp(if (style == ButtonStyle.GHOST) 8 else 12), 0)
            setOnClickListener { onClick() }
        }
    }

    /** Two buttons side by side, or stacked where large text would break their words. */
    fun buttonPair(first: Button, second: Button) = LinearLayout(activity).apply {
        val configuration = resources.configuration
        val sideBySide = configuration.screenWidthDp / configuration.fontScale >= MIN_PAIR_WIDTH
        orientation = if (sideBySide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (sideBySide) {
            addView(first, LinearLayout.LayoutParams(0, -2, 1f))
            addView(second, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        } else {
            addView(second, stacked(0))
            addView(first, stacked(12))
        }
    }

    private fun buttonBackground(style: ButtonStyle, ink: Int): RippleDrawable {
        fun box(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(3).toFloat()
        }
        val enabled = when (style) {
            ButtonStyle.PRIMARY -> box(activity.getColor(R.color.accent))
            ButtonStyle.SECONDARY -> box(activity.getColor(R.color.surface)).apply {
                setStroke(dp(1), activity.getColor(R.color.line_2))
            }
            ButtonStyle.GHOST -> box(Color.TRANSPARENT)
        }
        // A refused button loses its fill and gets a dashed frame, so colour is never the only sign.
        val disabled = box(Color.TRANSPARENT).apply {
            if (style != ButtonStyle.GHOST) {
                setStroke(dp(1), activity.getColor(R.color.line_2), dp(3).toFloat(), dp(3).toFloat())
            }
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), disabled)
            addState(intArrayOf(), enabled)
        }
        return RippleDrawable(ColorStateList.valueOf(ink and 0x00FFFFFF or RIPPLE_ALPHA), states, box(Color.WHITE))
    }

    fun rule(): View = line().apply { layoutParams = LinearLayout.LayoutParams(-1, dp(1)) }

    fun verticalRule(): View = line().apply { layoutParams = LinearLayout.LayoutParams(dp(1), -1) }

    private fun line() = View(activity).apply { setBackgroundColor(activity.getColor(R.color.line)) }

    fun panel(orientation: Int = LinearLayout.VERTICAL) = LinearLayout(activity).apply {
        this.orientation = orientation
        background = GradientDrawable().apply {
            setColor(activity.getColor(R.color.surface))
            setStroke(dp(1), activity.getColor(R.color.line))
            cornerRadius = dp(2).toFloat()
        }
        // Keeps the content inside the frame's line.
        setPadding(dp(1), dp(1), dp(1), dp(1))
    }

    fun panelHead(title: String, end: View? = null): View = column().apply {
        addView(line(label(title), end))
        addView(rule())
    }

    /** A named value, with an optional action at the end edge. */
    fun row(name: String, value: TextView, action: View? = null): View {
        val label = text(name, 13f, R.color.text_2)
        if (action == null) return line(label, value.apply { gravity = Gravity.END })
        val start = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label)
            addView(value, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        }
        return line(start, action)
    }

    private fun line(start: View, end: View?) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(TOUCH_TARGET)
        setPadding(dp(14), dp(4), dp(if (end is Button) 6 else 14), dp(4))
        addView(start, LinearLayout.LayoutParams(0, -2, 1f))
        end?.let { addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) }) }
    }

    fun fact(name: String, value: TextView): View = column().apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(6), dp(10), dp(6))
        addView(label(name))
        addView(value, stacked(2))
    }

    fun warningRow(message: String): View = status().apply {
        isSingleLine = false
        setPadding(dp(14), dp(12), dp(14), dp(12))
        show(StatusKind.WARN, message)
    }

    /** One line about something that failed or finished; hidden until it has a message. */
    fun notice() = text("", 13.5f, R.color.err).apply {
        visibility = View.GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun emptyPanel(icon: Int, message: String, action: View? = null): View = panel().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(44), dp(24), dp(44))
        addView(icon(icon, R.color.text_3), LinearLayout.LayoutParams(dp(28), dp(28)))
        addView(text(message, 16f).apply { gravity = Gravity.CENTER }, stacked(14))
        action?.let { addView(it, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(16) }) }
    }

    fun header(title: String, end: View, count: View? = null): View = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(TOUCH_TARGET)
        addView(text(title, 22f, weight = FontWeight.SEMIBOLD).apply {
            letterSpacing = -0.01f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
        })
        count?.let { addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) }) }
        addView(View(activity), LinearLayout.LayoutParams(0, 0, 1f))
        addView(end)
    }

    private fun icon(id: Int, color: Int) = ImageView(activity).apply {
        setImageResource(id)
        imageTintList = ColorStateList.valueOf(activity.getColor(color))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** The whole screen: the band, the scrolling page on the dotted ground, and the bottom tabs. */
    fun screen(current: ScreenTab, onOther: () -> Unit, content: LinearLayout.() -> Unit): View {
        val band = band()
        val tabs = tabs(current, onOther)
        val side = maxOf(PAGE_PADDING, (activity.resources.configuration.screenWidthDp - MAX_PAGE_WIDTH) / 2)
        val page = column().apply {
            setPadding(dp(side), dp(12), dp(side), dp(24))
            content()
        }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(page)
        }
        val root = column().apply {
            background = DottedGround(activity.getColor(R.color.ground), activity.getColor(R.color.ground_dot), density)
            addView(band)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(tabs)
        }
        applySystemBars(root, band, scroll, tabs)
        return root
    }

    private fun band() = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(activity.getColor(R.color.band))
        val mark = FrameLayout(activity).apply {
            clipToOutline = true
            background = GradientDrawable().apply { cornerRadius = dp(3).toFloat() }
            // Launcher layers keep a margin around the mark; the larger size crops it away.
            for (layer in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
                addView(
                    ImageView(activity).apply { setImageResource(layer) },
                    FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER),
                )
            }
        }
        val content = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(PAGE_PADDING), 0, dp(PAGE_PADDING), 0)
            addView(mark, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(
                text(activity.getString(R.string.app_name), 16f, R.color.on_band, FontWeight.SEMIBOLD),
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) },
            )
            addView(number(activity.getString(R.string.build_label, BuildConfig.VERSION_CODE), 12f, R.color.on_band_2))
        }
        addView(content, LinearLayout.LayoutParams(-1, -2))
    }

    private fun tabs(current: ScreenTab, onOther: () -> Unit) = LinearLayout(activity).apply {
        setBackgroundColor(activity.getColor(R.color.surface))
        ScreenTab.entries.forEach { tab ->
            val selected = tab == current
            val color = if (selected) R.color.accent_text else R.color.text_3
            val item = column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                isSelected = selected
                contentDescription = activity.getString(tab.label)
                val edge = if (selected) R.color.accent else R.color.line
                val edgeBox = FrameLayout(activity).apply {
                    addView(
                        View(activity).apply { setBackgroundColor(activity.getColor(edge)) },
                        FrameLayout.LayoutParams(-1, dp(if (selected) 2 else 1)),
                    )
                }
                addView(edgeBox, LinearLayout.LayoutParams(-1, dp(2)))
                addView(icon(tab.icon, color), LinearLayout.LayoutParams(dp(20), dp(20)).apply { topMargin = dp(9) })
                addView(text(activity.getString(tab.label), 12f, color, FontWeight.MEDIUM).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(2)
                    bottomMargin = dp(8)
                })
                if (!selected) {
                    background = RippleDrawable(
                        ColorStateList.valueOf(activity.getColor(R.color.line)),
                        null,
                        ColorDrawable(Color.WHITE),
                    )
                    isFocusable = true
                    setOnClickListener { onOther() }
                }
            }
            addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    /** Draws behind the system bars and pads the band and the tabs by them, as Android 15 and later require. */
    private fun applySystemBars(root: View, band: View, page: View, tabs: View) {
        val window = activity.window
        val night = activity.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            if (night) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = systemBars(insets)
            band.setPadding(bars.left, bars.top, bars.right, 0)
            page.setPadding(bars.left, 0, bars.right, 0)
            tabs.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }
    }

    private class Bars(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun systemBars(insets: WindowInsets): Bars {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return Bars(bars.left, bars.top, bars.right, bars.bottom)
        }
        @Suppress("DEPRECATION")
        return Bars(
            insets.systemWindowInsetLeft,
            insets.systemWindowInsetTop,
            insets.systemWindowInsetRight,
            insets.systemWindowInsetBottom,
        )
    }

    private companion object {
        const val TOUCH_TARGET = 48
        const val PAGE_PADDING = 16
        const val MAX_PAGE_WIDTH = 560
        const val MIN_PAIR_WIDTH = 320
        const val RIPPLE_ALPHA = 0x33000000
    }
}

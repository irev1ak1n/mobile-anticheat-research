package dev.rapidfire.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
import android.widget.SeekBar
import android.widget.TextView
import dev.rapidfire.R
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

fun Context.dpf(value: Float): Float = value * resources.displayMetrics.density

fun Context.styledText(
    text: CharSequence = "",
    size: Float = 13f,
    color: Int = Palette.text,
    typeface: Typeface = Fonts.sans,
    spacing: Float = 0f,
    caps: Boolean = false,
) = TextView(this).apply {
    this.text = text
    textSize = size
    this.typeface = typeface
    letterSpacing = spacing
    isAllCaps = caps
    includeFontPadding = false
    setTextColor(color)
}

fun Context.boxed(fill: Int, stroke: Int) = GradientDrawable().apply {
    setColor(fill)
    setStroke(dp(1), stroke)
}

fun Context.rippled(background: Drawable): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), background, null)

fun linearParams(width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(width, height, weight)

/** Hairline plus the title and number that start each group of settings. */
fun Context.sectionHeader(title: CharSequence, number: CharSequence) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    addView(View(context).apply { setBackgroundColor(Palette.line) }, linearParams(height = dp(1)))
    val row = LinearLayout(context).apply {
        gravity = Gravity.BOTTOM
        setPadding(0, dp(14), 0, 0)
        addView(
            styledText(title, size = 21f, typeface = Fonts.display, spacing = 0.02f, caps = true),
            linearParams(width = 0, weight = 1f),
        )
        addView(styledText(number, size = 11f, color = Palette.muted, typeface = Fonts.mono))
    }
    addView(row)
    layoutParams = linearParams().apply { topMargin = dp(18) }
}

fun Context.fieldLabel(text: CharSequence) = styledText(
    text,
    size = 10.5f,
    color = Palette.soft,
    spacing = 0.06f,
    caps = true,
).apply { setPadding(0, dp(14), 0, dp(7)) }

fun Context.hint(text: CharSequence) = styledText(text, size = 11f, color = Palette.muted, typeface = Fonts.mono).apply {
    setLineSpacing(0f, 1.25f)
    setPadding(0, dp(10), 0, 0)
}

/** The RAPIDFIRE. title with the bolt, shared by every screen. */
class Masthead(context: Context) : LinearLayout(context) {

    init {
        val title = SpannableString("RAPIDFIRE.").apply {
            setSpan(ForegroundColorSpan(Palette.red), length - 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val texts = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(context.styledText(title, size = 46f, typeface = Fonts.display, spacing = -0.01f))
            addView(
                context.styledText(
                    context.getString(R.string.brand_subtitle),
                    size = 10.5f,
                    color = Palette.muted,
                    typeface = Fonts.mono,
                    spacing = 0.3f,
                    caps = true,
                ).apply { setPadding(0, context.dp(4), 0, 0) },
            )
        }
        addView(texts, linearParams(width = 0, weight = 1f))
        addView(BoltView(context), linearParams(context.dp(30), context.dp(34)).apply { topMargin = context.dp(4) })
        setPadding(context.dp(14), context.dp(12), context.dp(14), 0)
    }
}

class BoltView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.red }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val sx = width / 220f
        val sy = height / 250f
        path.reset()
        BOLT.forEachIndexed { index, (x, y) ->
            if (index == 0) path.moveTo(x * sx, y * sy) else path.lineTo(x * sx, y * sy)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private companion object {
        val BOLT = listOf(
            150f to 0f, 205f to 0f, 150f to 92f, 214f to 92f, 76f to 250f, 106f to 128f, 52f to 128f,
        )
    }
}

class SegmentedControl(
    context: Context,
    labels: List<CharSequence>,
    private val accent: Boolean,
    private val onSelected: (Int) -> Unit,
) : LinearLayout(context) {

    private val segments = labels.mapIndexed { index, label ->
        val verticalPadding = context.dp(if (accent) 12 else 15)
        context.styledText(
            label,
            size = if (accent) 10f else 11f,
            typeface = Fonts.sansBold,
            spacing = 0.05f,
            caps = true,
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, verticalPadding, 0, verticalPadding)
            isClickable = true
            setOnClickListener {
                selectedIndex = index
                onSelected(index)
            }
        }
    }

    /** Selecting from code does not call the listener; -1 shows nothing selected. */
    var selectedIndex = -1
        set(value) {
            field = value
            restyle()
        }

    init {
        segments.forEachIndexed { index, view ->
            val params = linearParams(width = 0, weight = 1f)
            if (index > 0) params.marginStart = -context.dp(1)
            addView(view, params)
        }
        restyle()
    }

    private fun restyle() {
        val selectedFill = if (accent) Palette.red else Palette.light
        val selectedText = if (accent) Color.WHITE else Palette.onLight
        segments.forEachIndexed { index, view ->
            val selected = index == selectedIndex
            val fill = if (selected) selectedFill else Color.TRANSPARENT
            val stroke = if (selected) selectedFill else Palette.lineStrong
            view.setTextColor(if (selected) selectedText else Palette.text)
            view.background = context.rippled(context.boxed(fill, stroke))
            view.isSelected = selected
        }
    }
}

class StateToggle(
    context: Context,
    description: CharSequence,
    private val onChange: (Boolean) -> Unit,
) : LinearLayout(context) {

    private val stateText = context.styledText(size = 10f, typeface = Fonts.monoBold, spacing = 0.06f)
    private val square = View(context)

    /** Setting it from code does not call the listener. */
    var checked = true
        set(value) {
            field = value
            render()
        }

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = context.rippled(context.boxed(Color.TRANSPARENT, Palette.lineStrong))
        setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
        addView(stateText)
        addView(square, linearParams(context.dp(7), context.dp(7)).apply { marginStart = context.dp(6) })
        contentDescription = description
        isClickable = true
        isFocusable = true
        setOnClickListener {
            checked = !checked
            onChange(checked)
        }
        render()
    }

    private fun render() {
        val label = context.getString(if (checked) R.string.pill_on else R.string.pill_off)
        stateText.text = label
        stateDescription = label
        square.setBackgroundColor(if (checked) Palette.red else Palette.muted)
    }
}

class ActionButton(context: Context, filled: Boolean, symbol: Symbol? = null) : LinearLayout(context) {

    private val labelView = context.styledText(size = 12f, typeface = Fonts.sansBold, spacing = 0.05f, caps = true)

    var label: CharSequence
        get() = labelView.text
        set(value) {
            labelView.text = value
        }

    var filled = filled
        set(value) {
            field = value
            restyle()
        }

    init {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(16), context.dp(15), context.dp(16), context.dp(15))
        addView(labelView, linearParams(width = 0, weight = 1f))
        symbol?.let { addView(SymbolView(context, it), linearParams(context.dp(14), context.dp(14))) }
        isClickable = true
        isFocusable = true
        restyle()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.4f
    }

    fun centerLabel() {
        labelView.gravity = Gravity.CENTER
    }

    private fun restyle() {
        val look = if (filled) context.boxed(Palette.red, Palette.red) else context.boxed(Color.TRANSPARENT, Palette.lineStrong)
        background = context.rippled(look)
    }
}

enum class Symbol { ARROW, MOVE }

/** Small icons drawn by hand, so they look the same on every phone font. */
class SymbolView(context: Context, private val symbol: Symbol) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.text
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(1.6f)
        strokeCap = Paint.Cap.SQUARE
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        when (symbol) {
            Symbol.ARROW -> {
                canvas.drawLine(0.15f * w, 0.85f * h, 0.85f * w, 0.15f * h, paint)
                canvas.drawLine(0.3f * w, 0.15f * h, 0.85f * w, 0.15f * h, paint)
                canvas.drawLine(0.85f * w, 0.15f * h, 0.85f * w, 0.7f * h, paint)
            }
            Symbol.MOVE -> {
                canvas.drawLine(0.5f * w, 0.05f * h, 0.5f * w, 0.95f * h, paint)
                canvas.drawLine(0.05f * w, 0.5f * h, 0.95f * w, 0.5f * h, paint)
                for ((dx, dy) in listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)) {
                    val tipX = (0.5f + 0.45f * dx) * w
                    val tipY = (0.5f + 0.45f * dy) * h
                    val back = 0.18f
                    val sideX = if (dx == 0) back * w else 0f
                    val sideY = if (dy == 0) back * h else 0f
                    val baseX = tipX - dx * back * w
                    val baseY = tipY - dy * back * h
                    canvas.drawLine(tipX, tipY, baseX - sideX, baseY - sideY, paint)
                    canvas.drawLine(tipX, tipY, baseX + sideX, baseY + sideY, paint)
                }
            }
        }
    }
}

/** A coloured square and the word RUNNING or OFFLINE. */
class StatusIndicator(context: Context, private val offlineColor: Int) : LinearLayout(context) {
    private val square = View(context)
    private val label = context.styledText(size = 10f, color = Palette.muted, typeface = Fonts.mono, spacing = 0.08f, caps = true)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(square, linearParams(context.dp(8), context.dp(8)).apply { marginEnd = context.dp(6) })
        addView(label)
        update(false)
    }

    fun update(running: Boolean) {
        label.text = context.getString(if (running) R.string.status_running else R.string.status_offline)
        square.setBackgroundColor(if (running) Palette.ok else offlineColor)
    }
}

/** A name, its current value and a red-filled slider bound to one integer setting. */
class LabeledSlider(
    context: Context,
    name: CharSequence,
    private val range: IntRange,
    private val setting: KMutableProperty0<Int>,
    private val format: (Int) -> String,
    private val onChanged: () -> Unit,
    private val onFinished: () -> Unit,
) : LinearLayout(context) {

    private val valueView = context.styledText(size = 17f, typeface = Fonts.display, spacing = 0.03f, caps = true)
    private val seekBar = SeekBar(context)

    init {
        orientation = VERTICAL
        val header = LinearLayout(context).apply {
            gravity = Gravity.BOTTOM
            addView(
                context.styledText(name, size = 11f, typeface = Fonts.sansBold),
                linearParams(width = 0, weight = 1f),
            )
            addView(valueView)
        }
        addView(header, linearParams().apply { topMargin = context.dp(14) })
        addView(createSeekBar(name), linearParams())
        addView(TickView(context).apply { setPadding(thumbHalfWidth(), 0, thumbHalfWidth(), 0) }, linearParams(height = context.dp(9)))
    }

    fun update() {
        seekBar.progress = setting.get() - range.first
        valueView.text = format(setting.get())
    }

    private fun thumbHalfWidth() = context.dp(THUMB_WIDTH_DP) / 2

    private fun createSeekBar(name: CharSequence): SeekBar {
        val track = GradientDrawable().apply { setColor(Palette.track) }
        val filled = ClipDrawable(GradientDrawable().apply { setColor(Palette.red) }, Gravity.START, ClipDrawable.HORIZONTAL)
        val layers = LayerDrawable(arrayOf(track, filled)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            repeat(2) {
                setLayerHeight(it, context.dp(8))
                setLayerGravity(it, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)
            }
        }
        val thumb = GradientDrawable().apply {
            setColor(Palette.light)
            cornerRadius = context.dpf(2f)
            setSize(context.dp(THUMB_WIDTH_DP), context.dp(30))
        }
        return seekBar.apply {
            max = range.last - range.first
            progressDrawable = layers
            this.thumb = thumb
            splitTrack = false
            contentDescription = name
            setPadding(thumbHalfWidth(), context.dp(6), thumbHalfWidth(), context.dp(6))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    setting.set(progress + range.first)
                    onChanged()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

                override fun onStopTrackingTouch(seekBar: SeekBar) = onFinished()
            })
        }
    }

    private class TickView(context: Context) : View(context) {
        private val paint = Paint().apply {
            color = Palette.tick
            strokeWidth = context.dpf(1f)
        }

        override fun onDraw(canvas: Canvas) {
            val span = width - paddingLeft - paddingRight
            for (index in 0..TICKS) {
                val x = paddingLeft + span * index / TICKS.toFloat()
                canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            }
        }

        private companion object {
            const val TICKS = 12
        }
    }

    private companion object {
        const val THUMB_WIDTH_DP = 18
    }
}

/** A bordered box with a title strip, used by the diagnostics screen. */
class Panel(context: Context, title: CharSequence, trailing: View? = null) : LinearLayout(context) {

    init {
        orientation = VERTICAL
        background = context.boxed(Color.TRANSPARENT, Palette.lineStrong)
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.panel)
            setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
            addView(
                context.styledText(title, size = 12f, typeface = Fonts.monoBold, spacing = 0.1f, caps = true),
                linearParams(width = 0, weight = 1f),
            )
            trailing?.let { addView(it) }
        }
        addView(header)
        layoutParams = linearParams().apply { topMargin = context.dp(12) }
    }

    fun addRow(label: CharSequence, value: View) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
            addView(
                context.styledText(label, size = 12f, color = Palette.muted, typeface = Fonts.mono, spacing = 0.1f, caps = true),
                linearParams(width = 0, weight = 1f),
            )
            addView(value)
        }
        addView(row)
    }
}

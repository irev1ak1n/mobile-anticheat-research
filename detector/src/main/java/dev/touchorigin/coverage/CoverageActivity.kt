package dev.touchorigin.coverage

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

/**
 * One way of reading touches per run, built the way an app or a game might do it, with Android's
 * sensitive-view protection set at a chosen place. Every consumer logs what actually reaches it.
 *
 * Start with `--es receiver <id> --es label <name>`. The receivers are described in
 * `research/EXPERIMENT_PLAN.md`.
 */
@SuppressLint("ClickableViewAccessibility")
class CoverageActivity : Activity() {

    private val rows = ArrayList<String>()
    private var label = "coverage"
    private lateinit var primary: View
    private var secondary: View? = null

    /** Touches that nothing below consumed arrive here only in the receivers that ask for it. */
    private var readsInActivity = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        label = intent.getStringExtra("label") ?: label
        val receiver = intent.getStringExtra("receiver") ?: "P1"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
            addView(
                TextView(context).apply { text = "Receiver $receiver" },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.35f),
            )
            addView(build(receiver), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.65f))
        }
        setContentView(root)
    }

    private fun build(receiver: String): View = when (receiver) {
        "P1" -> consumer("view").also { primary = protect(it) }
        "P2" -> surface().also { primary = protect(it) }
        "P3" -> FrameLayout(this).also { parent ->
            protect(parent)
            parent.addView(surface().also { primary = it })
        }
        "P4" -> surface().also { primary = it }
        "P5" -> FrameLayout(this).also { parent ->
            parent.setOnTouchListener { _, event -> false.also { log("parent", event) } }
            parent.addView(consumer("child").also { primary = protect(it) })
            readsInActivity = true
        }
        // The override is dispatchTouchEvent below, logged as "window".
        "P6" -> FrameLayout(this).also { content ->
            protect(content)
            content.addView(consumer("view").also { primary = it })
        }
        "P9" -> consumer("view").also {
            it.filterTouchesWhenObscured = true
            primary = it
        }
        // Residual harm: a protected control and an unprotected area beside it.
        "R" -> LinearLayout(this).also { split ->
            split.orientation = LinearLayout.VERTICAL
            val half = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            val elsewhere = consumer("elsewhere").also { secondary = it }
            val control = consumer("control").also { primary = protect(it) }
            split.addView(elsewhere, half)
            split.addView(control, half)
        }
        else -> throw IllegalArgumentException("unknown receiver $receiver")
    }

    private fun protect(view: View) = view.apply {
        setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
    }

    private fun consumer(name: String): View = object : View(this) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            log(name, event)
            return true
        }
    }.apply { setBackgroundColor(if (name == "elsewhere") 0xFF455A64.toInt() else 0xFF3F51B5.toInt()) }

    private fun surface(): SurfaceView = SurfaceView(this as Context).apply {
        setOnTouchListener { _, event -> true.also { log("listener", event) } }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        log("window", event)
        return super.dispatchTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (readsInActivity) log("activity", event)
        return super.onTouchEvent(event)
    }

    private fun log(consumer: String, event: MotionEvent) {
        val index = event.actionIndex
        val action = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> "DOWN"
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> "UP"
            MotionEvent.ACTION_MOVE -> "MOVE"
            MotionEvent.ACTION_CANCEL -> "CANCEL"
            else -> "OTHER"
        }
        rows += "$consumer,$action,${event.getToolType(index)},${event.deviceId}," +
            "0x${Integer.toHexString(event.flags)},${event.getX(index)},${event.getY(index)},${event.eventTimeNanos}"
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        primary.post {
            writeBounds("target.txt", primary)
            secondary?.let { writeBounds("other.txt", it) }
        }
    }

    private fun writeBounds(name: String, view: View) {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val (left, top) = location
        File(filesDir, name).writeText("$left $top ${left + view.width} ${top + view.height}\n")
    }

    override fun onStop() {
        super.onStop()
        val header = "consumer,action,toolType,deviceId,flags,x,y,eventNs"
        File(filesDir, "$label.csv").writeText((listOf(header) + rows).joinToString("\n", postfix = "\n"))
    }
}

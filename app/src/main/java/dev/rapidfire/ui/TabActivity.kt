package dev.rapidfire.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.rapidfire.MainActivity
import dev.rapidfire.R
import dev.rapidfire.about.AboutActivity
import dev.rapidfire.diagnostics.DiagnosticsActivity
import dev.rapidfire.settings.TriggerSettings

enum class Tab(val label: Int, val screen: Class<out Activity>) {
    CONTROL(R.string.tab_control, MainActivity::class.java),
    DIAGNOSTICS(R.string.tab_diagnostics, DiagnosticsActivity::class.java),
    ABOUT(R.string.tab_about, AboutActivity::class.java),
}

/** A screen with the shared header on top and the three-tab bar at the bottom. */
abstract class TabActivity(private val tab: Tab) : Activity() {

    protected lateinit var body: LinearLayout
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TriggerSettings.load(this)

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(14), dp(24))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Masthead(this@TabActivity))
            addView(
                View(this@TabActivity).apply { setBackgroundColor(Palette.red) },
                linearParams(height = dp(3)).apply { setMargins(dp(14), dp(12), dp(14), 0) },
            )
            addView(body)
        }
        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(column)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.background)
            applySystemBarPadding()
            addView(scrollView, linearParams(height = 0, weight = 1f))
            addView(View(this@TabActivity).apply { setBackgroundColor(Palette.line) }, linearParams(height = dp(1)))
            addView(TabBar(this@TabActivity, tab, ::openTab))
        }
        setContentView(root)

        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.tab_fade_in, R.anim.tab_hold)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.tab_hold, R.anim.tab_fade_out)
        slideBodyIn(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        slideBodyIn(intent)
    }

    private fun openTab(target: Tab) {
        if (target == tab) return
        val intent = Intent(this, target.screen).putExtra(EXTRA_FROM_TAB, tab.ordinal)
        if (target == Tab.CONTROL) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.tab_fade_in, R.anim.tab_hold)
        if (tab != Tab.CONTROL) finish()
    }

    // The header and tab bar stay in place; only the content slides in from the side of the tab.
    private fun slideBodyIn(source: Intent) {
        val from = source.getIntExtra(EXTRA_FROM_TAB, -1)
        if (from < 0) return
        source.removeExtra(EXTRA_FROM_TAB)

        val direction = if (tab.ordinal > from) 1f else -1f
        body.translationX = direction * dp(36)
        body.alpha = 0f
        body.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(280)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    private companion object {
        const val EXTRA_FROM_TAB = "from_tab"
    }
}

private class TabBar(context: Context, current: Tab, onTab: (Tab) -> Unit) : LinearLayout(context) {

    init {
        setBackgroundColor(Palette.background)
        setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(10))
        Tab.entries.forEachIndexed { index, tab ->
            val selected = tab == current
            val button = context.styledText(
                context.getString(tab.label),
                size = 10.5f,
                color = Color.WHITE,
                typeface = Fonts.sansBold,
                spacing = 0.05f,
                caps = true,
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, context.dp(14), 0, context.dp(14))
                val fill = if (selected) Palette.red else Palette.background
                val stroke = if (selected) Palette.red else Palette.lineStrong
                background = context.rippled(context.boxed(fill, stroke))
                isSelected = selected
                isClickable = true
                setOnClickListener { onTab(tab) }
            }
            val params = linearParams(width = 0, weight = 1f)
            if (index > 0) params.marginStart = -context.dp(1)
            addView(button, params)
        }
    }
}

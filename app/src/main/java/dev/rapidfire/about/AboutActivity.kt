package dev.rapidfire.about

import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import dev.rapidfire.R
import dev.rapidfire.ui.ActionButton
import dev.rapidfire.ui.Fonts
import dev.rapidfire.ui.Palette
import dev.rapidfire.ui.Symbol
import dev.rapidfire.ui.Tab
import dev.rapidfire.ui.TabActivity
import dev.rapidfire.ui.dp
import dev.rapidfire.ui.linearParams
import dev.rapidfire.ui.styledText

class AboutActivity : TabActivity(Tab.ABOUT) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val info = packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        addVersionBlock(info.versionName ?: "")
        addDocumentationBlock()
        addLimitationsBlock()
        addSystemBlock(versionName = info.versionName ?: "", versionCode = info.longVersionCode.toInt())
    }

    private fun addVersionBlock(versionName: String) = addBlock(R.string.section_version, "01") {
        addView(
            styledText("V$versionName", size = 40f, typeface = Fonts.monoBold),
            linearParams().apply { topMargin = dp(6) },
        )
        addView(bodyText(getString(R.string.about_tagline)))
    }

    private fun addDocumentationBlock() = addBlock(R.string.section_documentation, "02") {
        addView(docButton(R.string.user_guide, R.string.user_guide_text))
        addView(docButton(R.string.technical_details, R.string.technical_details_text))
    }

    private fun addLimitationsBlock() = addBlock(R.string.section_limits, "03") {
        getString(R.string.limits_note).lines().filter { it.isNotBlank() }.forEach { addView(bullet(it)) }
    }

    private fun addSystemBlock(versionName: String, versionCode: Int) = addBlock(R.string.section_system, "04") {
        val rows = listOf(
            R.string.app_version to getString(R.string.version_format, versionName, versionCode),
            R.string.target_sdk to SystemInfo.androidLabel(applicationInfo.targetSdkVersion),
            R.string.min_sdk to SystemInfo.androidLabel(applicationInfo.minSdkVersion),
            R.string.architecture to (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"),
        )
        addView(View(context), linearParams(height = dp(8)))
        rows.forEach { (label, value) -> addView(tableRow(getString(label), value)) }
    }

    private fun addBlock(title: Int, number: String, content: LinearLayout.() -> Unit) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            val header = LinearLayout(context).apply {
                addView(
                    styledText(getString(title), size = 22f, typeface = Fonts.display, caps = true),
                    linearParams(width = 0, weight = 1f),
                )
                addView(styledText(number, size = 12f, color = Palette.muted, typeface = Fonts.monoBold))
            }
            addView(header)
            content()
        }
        val block = LinearLayout(this).apply {
            addView(View(context).apply { setBackgroundColor(Palette.red) }, linearParams(width = dp(4), height = LinearLayout.LayoutParams.MATCH_PARENT))
            addView(column, linearParams(width = 0, weight = 1f))
        }
        body.addView(block, linearParams().apply { topMargin = dp(18) })
    }

    private fun bodyText(text: String) = styledText(text, size = 12f, color = Palette.soft, typeface = Fonts.mono).apply {
        setLineSpacing(0f, 1.3f)
        setPadding(0, dp(4), 0, 0)
    }

    private fun docButton(label: Int, text: Int) = ActionButton(this, filled = false, symbol = Symbol.ARROW).apply {
        this.label = getString(label)
        setOnClickListener { showDocument(label, text) }
        layoutParams = linearParams().apply { topMargin = dp(10) }
    }

    private fun bullet(text: String) = LinearLayout(this).apply {
        addView(View(context).apply { setBackgroundColor(Palette.muted) }, linearParams(dp(6), dp(6)).apply { topMargin = dp(5) })
        addView(bodyText(text).apply { setPadding(dp(10), 0, 0, 0) }, linearParams(width = 0, weight = 1f))
        layoutParams = linearParams().apply { topMargin = dp(9) }
    }

    private fun tableRow(label: String, value: String): LinearLayout {
        val row = LinearLayout(this).apply {
            setPadding(0, dp(10), 0, dp(10))
            addView(
                styledText(label, size = 12f, color = Palette.muted, typeface = Fonts.mono, caps = true),
                linearParams(width = 0, weight = 0.42f),
            )
            addView(styledText(value, size = 12f, typeface = Fonts.monoBold), linearParams(width = 0, weight = 0.58f))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            addView(View(context).apply { setBackgroundColor(Palette.lineStrong) }, linearParams(height = dp(1)))
        }
    }

    private fun showDocument(title: Int, text: Int) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(R.string.close, null)
            .show()
    }
}

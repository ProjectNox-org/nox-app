package eu.kanade.tachiyomi.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import eu.kanade.presentation.crash.CrashScreen
import eu.kanade.tachiyomi.ui.main.MainActivity

/**
 * Isolated crash recovery activity running in `:error_handler`.
 * Intentionally avoids BaseActivity/ThemingDelegate/Injekt dependencies so a failure in
 * preferences, database, or DI initialization can never crash the crash screen itself.
 */
class CrashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        runCatching { WindowCompat.setDecorFitsSystemWindows(window, false) }

        val exception = runCatching { GlobalExceptionHandler.getThrowableFromIntent(intent) }.getOrNull()

        try {
            setContent {
                CrashScreen(
                    exception = exception,
                    onRestartClick = { restartApplication() },
                )
            }
        } catch (renderError: Throwable) {
            setEmergencyFallbackView(exception, renderError)
        }
    }

    private fun restartApplication() {
        runCatching { finishAffinity() }
        val restartIntent = Intent(this@CrashActivity, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(restartIntent)
    }

    private fun setEmergencyFallbackView(primary: Throwable?, secondary: Throwable) {
        val stackText = buildString {
            appendLine("Project Nox Crash Recovery (Safe Fallback)")
            appendLine()
            appendLine(primary?.stackTraceToString() ?: "Unknown error")
            appendLine()
            appendLine("--- Secondary UI render error ---")
            appendLine(secondary.stackTraceToString())
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141218"))
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad * 2, pad, pad)
        }

        val titleView = TextView(this).apply {
            text = "O Project Nox encontrou um erro inesperado"
            textSize = 20f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        container.addView(titleView)

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        val bodyView = TextView(this).apply {
            text = stackText
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E6E0E9"))
            setTextIsSelectable(true)
        }
        scrollView.addView(bodyView)
        container.addView(scrollView)

        val copyBtn = Button(this).apply {
            text = "Copiar erro"
            setOnClickListener {
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("nox_crash", stackText))
                    Toast.makeText(this@CrashActivity, "Erro copiado", Toast.LENGTH_SHORT).show()
                }
            }
        }
        container.addView(copyBtn)

        val restartBtn = Button(this).apply {
            text = "Reiniciar aplicativo"
            setOnClickListener { restartApplication() }
        }
        container.addView(restartBtn)

        setContentView(container)
    }
}

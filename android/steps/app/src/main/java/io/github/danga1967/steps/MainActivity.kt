package io.github.danga1967.steps

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period

/**
 * Steps: reads daily step totals from Health Connect (where Samsung Health shares them)
 * and opens the Overview web app with them in the link:
 *   https://danga1967.github.io/Vigor/overview/#steps=2026-11-29:8432,...&at=<ms>
 * Overview saves them on the phone. Nothing is sent anywhere else.
 */
class MainActivity : ComponentActivity() {

    private val overviewUrl = "https://danga1967.github.io/Vigor/overview/"
    private val permissions = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private val days = 30L

    private lateinit var status: TextView
    private lateinit var primary: Button
    private lateinit var secondary: Button

    private val requestPermissions: ActivityResultLauncher<Set<String>> =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted: Set<String> ->
            if (granted.containsAll(permissions)) readAndOpen() else showNoPermission()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start()
    }

    private fun start() {
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> checkPermissionsThenRead()
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> show(
                "Health Connect needs an update before Steps can read your step count.",
                "Update Health Connect" to {
                    openUrl("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")
                },
                "Open Overview" to { openOverview(null) }
            )
            else -> show(
                "Health Connect isn't available on this phone, so Steps can't read your step count.",
                "Open Overview" to { openOverview(null) },
                null
            )
        }
    }

    private fun checkPermissionsThenRead() {
        show("Checking access to your steps…", null, null)
        lifecycleScope.launch {
            try {
                val granted = HealthConnectClient.getOrCreate(this@MainActivity)
                    .permissionController.getGrantedPermissions()
                if (granted.containsAll(permissions)) readAndOpen() else requestPermissions.launch(permissions)
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun readAndOpen() {
        show("Reading your steps…", null, null)
        lifecycleScope.launch {
            try {
                val client = HealthConnectClient.getOrCreate(this@MainActivity)
                val today = LocalDate.now()
                val start = today.minusDays(days - 1).atStartOfDay()
                val end = today.plusDays(1).atStartOfDay()
                val groups = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                        timeRangeSlicer = Period.ofDays(1)
                    )
                )
                // Health Connect merges phone + watch steps without double counting.
                val parts = groups.mapNotNull { g ->
                    g.result[StepsRecord.COUNT_TOTAL]?.let { "${g.startTime.toLocalDate()}:$it" }
                }
                openOverview(parts.joinToString(","))
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun openOverview(steps: String?) {
        val url = if (steps.isNullOrEmpty()) overviewUrl
        else overviewUrl + "#steps=" + steps + "&at=" + System.currentTimeMillis()
        openUrl(url)
        finish()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            showError(e)
        }
    }

    private fun askAgain() {
        requestPermissions.launch(permissions)
    }

    private fun showNoPermission() {
        show(
            "Steps needs permission to read your step count from Health Connect. " +
                "It only reads steps, and they stay on your phone.\n\n" +
                "If you don't see your steps after allowing it, open Samsung Health → Settings → Health Connect " +
                "and make sure Samsung Health is allowed to share Steps.",
            "Allow access" to { askAgain() },
            "Open Overview without steps" to { openOverview(null) }
        )
    }

    private fun showError(e: Exception) {
        show(
            "Something went wrong reading your steps:\n${e.message ?: e.javaClass.simpleName}",
            "Try again" to { start() },
            "Open Overview without steps" to { openOverview(null) }
        )
    }

    // ---- tiny UI built in code (no layout files) ----

    private fun buildUi() {
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(0xFFEEF1F5.toInt())
        }
        val title = TextView(this).apply {
            text = "Steps"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF1F3A5F.toInt())
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            textSize = 17f
            setTextColor(0xFF18202B.toInt())
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad)
        }
        primary = Button(this)
        secondary = Button(this)
        root.addView(title)
        root.addView(status)
        root.addView(primary)
        root.addView(secondary)
        setContentView(root)
    }

    private fun show(msg: String, a: Pair<String, () -> Unit>?, b: Pair<String, () -> Unit>?) {
        status.text = msg
        bind(primary, a)
        bind(secondary, b)
    }

    private fun bind(btn: Button, action: Pair<String, () -> Unit>?) {
        if (action == null) {
            btn.visibility = Button.GONE
        } else {
            btn.visibility = Button.VISIBLE
            btn.text = action.first
            btn.setOnClickListener { action.second() }
        }
    }
}

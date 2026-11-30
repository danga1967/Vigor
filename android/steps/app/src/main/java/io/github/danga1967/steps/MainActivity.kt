package io.github.danga1967.steps

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Steps: shows your daily step totals from Health Connect (where Samsung Health shares them).
 * Only Samsung Health's steps are counted, so the totals match the Samsung Health app.
 *
 * Two ways in:
 *  - Tapping the app icon shows your steps (today + last 7 days), with a button to send them to Overview.
 *  - Overview's "Refresh steps" button opens dpsteps://sync. Then Steps reads quietly and goes straight
 *    back to Overview with the numbers in the link:
 *      https://danga1967.github.io/Vigor/overview/#steps=2026-11-29:8432,...&at=<ms>
 * Overview saves them on the phone. Nothing is sent anywhere else.
 */
class MainActivity : ComponentActivity() {

    private val overviewUrl = "https://danga1967.github.io/Vigor/overview/"
    private val permissions = setOf(HealthPermission.getReadPermission(StepsRecord::class))
    private val days = 30L
    /** Count only Samsung Health's steps, so the number matches what Samsung Health shows.
     *  Without this, Health Connect adds steps other apps logged at times Samsung Health didn't. */
    private val samsungHealth = DataOrigin("com.sec.android.app.shealth")

    private val ink = 0xFF18202B.toInt()
    private val mute = 0xFF5D6878.toInt()
    private val navy = 0xFF1F3A5F.toInt()
    private val green = 0xFF0E6B5B.toInt()

    /** True when Overview asked for steps: read, hand them back, close. */
    private var syncMode = false
    /** Last read, newest day last: date to steps. */
    private var lastRead: List<Pair<LocalDate, Long>> = emptyList()

    private lateinit var content: LinearLayout

    private val requestPermissions: ActivityResultLauncher<Set<String>> =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted: Set<String> ->
            if (granted.containsAll(permissions)) load() else showNoPermission()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildFrame()
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        // Coming back to the app on its own: refresh the numbers.
        if (!syncMode && lastRead.isNotEmpty()) load()
    }

    private fun handle(i: Intent?) {
        syncMode = i?.data?.scheme == "dpsteps"
        start()
    }

    private fun start() {
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_AVAILABLE -> checkPermissionsThenLoad()
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> message(
                "Health Connect needs an update before Steps can read your step count.",
                "Update Health Connect" to {
                    openUrl("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")
                },
                null
            )
            else -> message("Health Connect isn't available on this phone, so Steps can't read your step count.", null, null)
        }
    }

    private fun checkPermissionsThenLoad() {
        if (lastRead.isEmpty()) message(if (syncMode) "Getting your steps for Overview…" else "Reading your steps…", null, null)
        lifecycleScope.launch {
            try {
                val granted = HealthConnectClient.getOrCreate(this@MainActivity)
                    .permissionController.getGrantedPermissions()
                if (granted.containsAll(permissions)) load() else askForAccess()
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun askForAccess() {
        requestPermissions.launch(permissions)
    }

    private fun load() {
        lifecycleScope.launch {
            try {
                val client = HealthConnectClient.getOrCreate(this@MainActivity)
                val today = LocalDate.now()
                val groups = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(
                            today.minusDays(days - 1).atStartOfDay(),
                            today.plusDays(1).atStartOfDay()
                        ),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = setOf(samsungHealth)
                    )
                )
                // Samsung Health already merges phone + watch steps without double counting.
                lastRead = groups.mapNotNull { g ->
                    g.result[StepsRecord.COUNT_TOTAL]?.let { g.startTime.toLocalDate() to it }
                }.sortedBy { it.first }
                if (syncMode) {
                    syncMode = false
                    sendToOverview()
                } else {
                    showSteps()
                }
            } catch (e: Exception) {
                showError(e)
            }
        }
    }

    private fun sendToOverview() {
        val parts = lastRead.joinToString(",") { "${it.first}:${it.second}" }
        val url = if (parts.isEmpty()) overviewUrl
        else overviewUrl + "#steps=" + parts + "&at=" + System.currentTimeMillis()
        openUrl(url)
        // Leave the Steps screen behind so Back from Overview doesn't land here mid-sync.
        if (intent?.data?.scheme == "dpsteps") finish() else showSteps()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            showError(e)
        }
    }

    // ---------------- screens ----------------

    private fun showSteps() {
        content.removeAllViews()
        val nf = NumberFormat.getIntegerInstance()
        val today = LocalDate.now()
        val todaySteps = lastRead.firstOrNull { it.first == today }?.second ?: 0L

        content.addView(label("TODAY", mute, 13f, bold = true))
        content.addView(label(nf.format(todaySteps), navy, 64f, bold = true).apply { setPadding(0, dp(2), 0, 0) })
        content.addView(label("steps · from Samsung Health", mute, 18f))
        content.addView(label(
            "Updated " + LocalTime.now().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)),
            mute, 13f
        ).apply { setPadding(0, dp(6), 0, dp(22)) })

        // Last 7 days, newest first, with a bar scaled to the best day.
        val week = (0L..6L).map { d -> today.minusDays(d) }.map { day ->
            day to (lastRead.firstOrNull { it.first == day }?.second ?: 0L)
        }
        val max = (week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = rounded(0xFFFFFFFF.toInt())
        }
        card.addView(label("Last 7 days", ink, 17f, bold = true, center = false).apply { setPadding(0, 0, 0, dp(6)) })
        val dayFmt = DateTimeFormatter.ofPattern("EEE, MMM d")
        week.forEach { (day, n) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            row.addView(label(if (day == today) "Today" else day.format(dayFmt), ink, 15f, center = false),
                LinearLayout.LayoutParams(dp(104), LinearLayout.LayoutParams.WRAP_CONTENT))
            val track = LinearLayout(this).apply { background = rounded(0xFFE2E7EE.toInt(), 5f) }
            val fill = View(this).apply { background = rounded(green, 5f) }
            val frac = n.toFloat() / max
            track.addView(fill, LinearLayout.LayoutParams(0, dp(10), frac))
            track.addView(View(this), LinearLayout.LayoutParams(0, dp(10), 1f - frac))
            row.addView(track, LinearLayout.LayoutParams(0, dp(10), 1f).apply { marginEnd = dp(10) })
            row.addView(label(nf.format(n), ink, 15f, bold = true, center = false).apply { gravity = Gravity.END },
                LinearLayout.LayoutParams(dp(68), LinearLayout.LayoutParams.WRAP_CONTENT))
            card.addView(row)
        }
        content.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        content.addView(button("Refresh") { load() }, buttonParams(dp(18)))
        content.addView(button("Send to Overview") { sendToOverview() }, buttonParams(dp(6)))
        content.addView(label(
            "Tip: in Overview, tap Refresh steps to pull these in without opening this app first.",
            mute, 13f
        ).apply { setPadding(0, dp(14), 0, 0) })
    }

    private fun showNoPermission() {
        message(
            "Steps needs permission to read your step count from Health Connect. " +
                "It only reads steps, and they stay on your phone.\n\n" +
                "If your steps show as 0 after allowing it, open Samsung Health → Settings → Health Connect " +
                "and make sure Samsung Health is allowed to share Steps.",
            "Allow access" to { askForAccess() },
            null
        )
    }

    private fun showError(e: Exception) {
        message(
            "Something went wrong reading your steps:\n${e.message ?: e.javaClass.simpleName}",
            "Try again" to { start() },
            null
        )
    }

    private fun message(msg: String, a: Pair<String, () -> Unit>?, b: Pair<String, () -> Unit>?) {
        content.removeAllViews()
        content.addView(label(msg, ink, 17f).apply { setPadding(0, dp(40), 0, dp(20)) })
        a?.let { content.addView(button(it.first, it.second), buttonParams(0)) }
        b?.let { content.addView(button(it.first, it.second), buttonParams(dp(6))) }
    }

    // ---------------- tiny UI helpers (no layout files) ----------------

    private fun buildFrame() {
        val pad = dp(20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(28), pad, pad)
        }
        root.addView(label("Steps", navy, 26f, bold = true).apply { setPadding(0, 0, 0, dp(18)) })
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(content)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFFEEF1F5.toInt())
            isFillViewport = true
            addView(root)
        })
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Float = 18f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * resources.displayMetrics.density
    }

    private fun label(text: String, color: Int, size: Float, bold: Boolean = false, center: Boolean = true) =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            if (center) gravity = Gravity.CENTER_HORIZONTAL
        }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 16f
        setOnClickListener { onClick() }
    }

    private fun buttonParams(top: Int) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = top }
}

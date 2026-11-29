package io.github.danga1967.steps

import android.app.Activity
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView

/** Shown by Health Connect when you ask how Steps uses your data. */
class PrivacyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val text = TextView(this).apply {
            textSize = 17f
            setPadding(pad, pad, pad, pad)
            text = "How Steps uses your data\n\n" +
                "Steps reads only your daily step totals from Health Connect, for the last 30 days.\n\n" +
                "It passes them to your Overview web app by opening it on this phone. Overview stores them " +
                "on this phone only to estimate the calories you burn.\n\n" +
                "Steps does not read any other health data, does not write anything to Health Connect, " +
                "and does not send your data to any server or third party."
        }
        setContentView(ScrollView(this).apply { addView(text) })
    }
}

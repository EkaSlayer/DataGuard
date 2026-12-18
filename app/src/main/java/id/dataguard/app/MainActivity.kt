package id.dataguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private lateinit var repo: UsageRepo
    private lateinit var root: LinearLayout

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        repo = UsageRepo(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply { addView(root) })
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        CheckJob.schedule(this)
    }

    override fun onResume() { super.onResume(); render() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(t: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size
        if (bold) setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun btn(t: String, onClick: () -> Unit) =
        Button(this).apply { text = t; setOnClickListener { onClick() } }

    private fun render() {
        root.removeAllViews()
        if (!repo.hasAccess()) {
            root.addView(tv("Izin diperlukan", 20f, true))
            root.addView(tv("DataGuard butuh \"Akses penggunaan\" untuk membaca statistik data. Data tidak dikirim ke mana pun."))
            root.addView(btn("Buka pengaturan izin") {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            })
            return
        }

        val used = repo.total(repo.cycleStart())
        val today = repo.total(repo.todayStart())
        val quotaBytes = (repo.quotaGb * 1024.0 * 1024 * 1024).toLong()

        root.addView(tv("Siklus ini", 14f))
        root.addView(tv(fmt(used), 32f, true))
        if (quotaBytes > 0) {
            val pct = (used * 100 / quotaBytes).toInt().coerceIn(0, 100)
            root.addView(
                ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = pct
                }
            )
            root.addView(
                tv("$pct% dari ${"%.1f".format(repo.quotaGb)} GB • sisa ${fmt((quotaBytes - used).coerceAtLeast(0))}")
            )
        }
        root.addView(tv("Hari ini: ${fmt(today)}"))

        root.addView(tv("Kuota & siklus", 18f, true).apply { setPadding(0, dp(20), 0, 0) })
        val quota = EditText(this).apply {
            hint = "Kuota (GB), mis. 20"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            if (repo.quotaGb > 0) setText(repo.quotaGb.toString())
        }
        val day = EditText(this).apply {
            hint = "Tanggal mulai siklus (1-28)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(repo.cycleDay.toString())
        }
        root.addView(quota); root.addView(day)
        root.addView(btn("Simpan") {
            repo.quotaGb = quota.text.toString().toFloatOrNull() ?: 0f
            repo.cycleDay = day.text.toString().toIntOrNull() ?: 1
            Thread { CheckJob.check(applicationContext) }.start()
            render()
        })
        root.addView(tv("Notifikasi muncul saat pemakaian mencapai 80% dan 100%.", 12f))

        root.addView(tv("Kontrol", 18f, true).apply { setPadding(0, dp(20), 0, 0) })
        root.addView(btn("Hemat Data (Data Saver)") {
            try { startActivity(Intent("android.settings.DATA_SAVER_SETTINGS")) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        })
        root.addView(btn("Pengaturan data seluler") {
            try { startActivity(Intent("android.settings.DATA_USAGE_SETTINGS")) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        })

        root.addView(tv("Aplikasi terboros (siklus ini)", 18f, true).apply { setPadding(0, dp(20), 0, 0) })
        root.addView(tv("Ketuk aplikasi untuk membatasi data latar belakangnya.", 12f))
        for ((uid, bytes) in repo.perApp(repo.cycleStart()).take(15)) {
            val (name, pkg) = repo.label(uid)
            root.addView(tv("$name — ${fmt(bytes)}").apply {
                setPadding(0, dp(10), 0, dp(10))
                if (pkg != null) setOnClickListener { openAppData(pkg) }
            })
        }
    }

    private fun openAppData(pkg: String) {
        try {
            startActivity(
                Intent("android.settings.IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS", Uri.parse("package:$pkg"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        }
    }
}

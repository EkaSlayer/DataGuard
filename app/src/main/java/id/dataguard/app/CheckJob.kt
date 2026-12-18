package id.dataguard.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

class CheckJob : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean {
        Thread {
            try { check(applicationContext) } finally { jobFinished(p, false) }
        }.start()
        return true
    }

    override fun onStopJob(p: JobParameters?) = false

    companion object {
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(1) != null) return
            js.schedule(
                JobInfo.Builder(1, ComponentName(ctx, CheckJob::class.java))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(false)
                    .build()
            )
        }

        fun check(ctx: Context) {
            val repo = UsageRepo(ctx)
            if (!repo.hasAccess() || repo.quotaGb <= 0f) return
            val start = repo.cycleStart()
            val used = repo.total(start)
            val quota = (repo.quotaGb * 1024.0 * 1024 * 1024).toLong()
            val level = when {
                used >= quota -> 100
                used >= quota * 0.8 -> 80
                else -> 0
            }
            val prefs = ctx.getSharedPreferences("dg", Context.MODE_PRIVATE)
            val key = "alert_$start"
            if (level > prefs.getInt(key, 0)) {
                prefs.edit().putInt(key, level).apply()
                val msg = if (level == 100)
                    "Kuota habis! Terpakai ${fmt(used)}. Matikan data seluler atau batasi aplikasi."
                else
                    "Pemakaian sudah 80% (${fmt(used)} dari ${"%.1f".format(repo.quotaGb)} GB)."
                notify(ctx, msg)
            }
        }

        private fun notify(ctx: Context, msg: String) {
            if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("quota", "Peringatan kuota", NotificationManager.IMPORTANCE_HIGH)
            )
            nm.notify(
                1,
                Notification.Builder(ctx, "quota")
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("DataGuard")
                    .setContentText(msg)
                    .setStyle(Notification.BigTextStyle().bigText(msg))
                    .setAutoCancel(true)
                    .build()
            )
        }
    }
}

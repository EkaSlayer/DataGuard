package id.dataguard.app

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import java.util.Calendar

class UsageRepo(private val ctx: Context) {
    private val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
    private val prefs = ctx.getSharedPreferences("dg", Context.MODE_PRIVATE)

    var quotaGb: Float
        get() = prefs.getFloat("quota", 0f)
        set(v) = prefs.edit().putFloat("quota", v).apply()
    var cycleDay: Int
        get() = prefs.getInt("day", 1)
        set(v) = prefs.edit().putInt("day", v.coerceIn(1, 28)).apply()

    fun hasAccess(): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun todayStart(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun cycleStart(): Long = Calendar.getInstance().apply {
        if (get(Calendar.DAY_OF_MONTH) < cycleDay) add(Calendar.MONTH, -1)
        set(Calendar.DAY_OF_MONTH, cycleDay)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun total(start: Long): Long {
        val b = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, start, System.currentTimeMillis())
        return b.rxBytes + b.txBytes
    }

    /** Pemakaian per aplikasi: (uid, bytes), terbesar dulu. */
    fun perApp(start: Long): List<Pair<Int, Long>> {
        val map = HashMap<Int, Long>()
        val stats = nsm.querySummary(ConnectivityManager.TYPE_MOBILE, null, start, System.currentTimeMillis())
        val b = NetworkStats.Bucket()
        while (stats.hasNextBucket()) {
            stats.getNextBucket(b)
            map[b.uid] = (map[b.uid] ?: 0L) + b.rxBytes + b.txBytes
        }
        stats.close()
        return map.filter { it.value > 0 }.toList().sortedByDescending { it.second }
    }

    fun label(uid: Int): Pair<String, String?> {
        val pm = ctx.packageManager
        val pkg = pm.getPackagesForUid(uid)?.firstOrNull()
        return when {
            uid == 1000 -> "Sistem Android" to null
            uid == NetworkStats.Bucket.UID_REMOVED -> "Aplikasi terhapus" to null
            uid == NetworkStats.Bucket.UID_TETHERING -> "Hotspot / tethering" to null
            pkg == null -> "UID $uid" to null
            else -> try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() to pkg
            } catch (e: Exception) { pkg to pkg }
        }
    }
}

fun fmt(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "${bytes / 1024} KB"
}

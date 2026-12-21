package com.iss.antiintrusion

import android.app.AppOpsManager
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Expérimental : lit quelle app a récemment utilisé micro/caméra/localisation. Exige la permission GET_APP_OPS_STATS (accordée via ADB). */
object AppOps {
    data class Access(val pkg: String, val what: String, val time: Long) {
        fun whenText(): String = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(Date(time))
    }

    fun recent(ctx: Context): Result<List<Access>> = try {
        val m = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val ops = arrayOf(AppOpsManager.OPSTR_RECORD_AUDIO, AppOpsManager.OPSTR_CAMERA, AppOpsManager.OPSTR_FINE_LOCATION)
        val getter = AppOpsManager::class.java.getMethod("getPackagesForOps", Array<String>::class.java)
        val list = getter.invoke(m, ops as Any) as? List<*> ?: emptyList<Any>()
        val out = mutableListOf<Access>()
        for (po in list) {
            if (po == null) continue
            val pkg = po.javaClass.getMethod("getPackageName").invoke(po) as String
            if (pkg == ctx.packageName) continue
            val entries = po.javaClass.getMethod("getOps").invoke(po) as? List<*> ?: continue
            for (e in entries) {
                if (e == null) continue
                val op = e.javaClass.getMethod("getOpStr").invoke(e) as String
                val t = e.javaClass.getMethod("getLastAccessTime", Int::class.javaPrimitiveType).invoke(e, 31) as Long
                if (t > 0) out += Access(pkg, when {
                    op.endsWith("record_audio") -> "Micro"
                    op.endsWith("camera") -> "Caméra"
                    else -> "Localisation" }, t)
            }
        }
        Result.success(out.sortedByDescending { it.time }.take(30))
    } catch (e: Throwable) {
        Result.failure(e)
    }
}

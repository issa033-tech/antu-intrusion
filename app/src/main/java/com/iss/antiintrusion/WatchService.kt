package com.iss.antiintrusion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Surveille micro/caméra et les nouvelles installations d'apps. */
class WatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var micActive = false
    private var nid = 100
    private lateinit var audio: AudioManager
    private lateinit var cam: CameraManager

    private val audioCb = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val active = configs.isNotEmpty()
            if (active && !micActive) alert("Micro actif", "Une application enregistre le son en ce moment.")
            micActive = active
        }
    }
    private val camCb = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            alert("Caméra active", "Une application utilise la caméra (id $cameraId).")
        }
    }
    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            val updated = i.action == Intent.ACTION_PACKAGE_REPLACED
            Thread {
                val r = try { Scanner.scan(c).firstOrNull { it.pkg == pkg } } catch (e: Exception) { null }
                val name = try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
                val verb = if (updated) "mise à jour" else "installée"
                when {
                    r?.known == true -> alert("ALERTE : stalkerware connu", "$name ($pkg) vient d'être $verb. Désinstalle-la.")
                    r != null && r.score >= 6 -> alert("App à risque $verb", "$name : risque ${r.score} (${r.granted.joinToString().ifEmpty { "hors boutique" }})")
                    else -> State.log("${now()} — $name $verb (aucun signal)")
                }
            }.start()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("watch", "Surveillance", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alerts", "Alertes", NotificationManager.IMPORTANCE_HIGH))
        val n = Notification.Builder(this, "watch").setContentTitle("Anti-Intrusion actif")
            .setContentText("Micro, caméra et nouvelles apps surveillés").setSmallIcon(android.R.drawable.ic_lock_idle_lock).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        audio = getSystemService(AudioManager::class.java)
        cam = getSystemService(CameraManager::class.java)
        audio.registerAudioRecordingCallback(audioCb, handler)
        cam.registerAvailabilityCallback(camCb, handler)
        val f = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package") }
        ContextCompat.registerReceiver(this, pkgReceiver, f, ContextCompat.RECEIVER_EXPORTED)
        State.watchOn.value = true
    }

    private fun now() = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date())

    private fun alert(title: String, text: String) {
        State.log("${now()} — $title")
        val n = Notification.Builder(this, "alerts").setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(nid++, n)
    }

    override fun onDestroy() {
        audio.unregisterAudioRecordingCallback(audioCb)
        cam.unregisterAvailabilityCallback(camCb)
        try { unregisterReceiver(pkgReceiver) } catch (_: Exception) { }
        State.watchOn.value = false
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null
}

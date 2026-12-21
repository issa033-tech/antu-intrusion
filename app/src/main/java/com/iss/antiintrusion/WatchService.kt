package com.iss.antiintrusion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Surveille l'usage du micro et de la caméra. Android ne révèle pas QUELLE app les utilise : on alerte sur le fait. */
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

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("watch", "Surveillance", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("alerts", "Alertes", NotificationManager.IMPORTANCE_HIGH))
        val n = Notification.Builder(this, "watch").setContentTitle("Anti-Intrusion actif")
            .setContentText("Surveillance du micro et de la caméra").setSmallIcon(android.R.drawable.ic_lock_idle_lock).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        audio = getSystemService(AudioManager::class.java)
        cam = getSystemService(CameraManager::class.java)
        audio.registerAudioRecordingCallback(audioCb, handler)
        cam.registerAvailabilityCallback(camCb, handler)
        State.watchOn.value = true
    }

    private fun alert(title: String, text: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date())
        State.log("$time — $title")
        val n = Notification.Builder(this, "alerts").setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(nid++, n)
    }

    override fun onDestroy() {
        audio.unregisterAudioRecordingCallback(audioCb)
        cam.unregisterAvailabilityCallback(camCb)
        State.watchOn.value = false
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null
}

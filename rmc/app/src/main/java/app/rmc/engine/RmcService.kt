package app.rmc.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import app.rmc.R
import app.rmc.data.SettingsStore
import app.rmc.ui.MainActivity

/**
 * the only visible thing while running: one quiet notification with start / stop.
 * no overlay, nothing drawn over the game.
 */
class RmcService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ARM, ACTION_CALIBRATE -> arm(intent.action == ACTION_CALIBRATE, intent)
            ACTION_TRIGGER -> Engine.session?.trigger(System.nanoTime())
            ACTION_STOP -> {
                Engine.session?.stop()
                Engine.session = null
                finishExtras(0)
                stopSelfClean()
            }
        }
        return START_NOT_STICKY
    }

    private var overlay: Overlay? = null
    private var recorder: Recorder? = null
    private var hub: CaptureHub? = null

    private fun arm(calibrate: Boolean, intent: Intent) {
        ensureChannel()
        val projData: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_PROJ, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_PROJ)
        val projCode = intent.getIntExtra(EXTRA_PROJ_CODE, 0)
        // the projection type has to be in the foreground call before the projection is taken
        startForegroundCompat(build("arming"), projData != null)
        finishExtras(0)
        Engine.session?.stop()
        Engine.restoreMacro(this)
        val m = Engine.macro
        if (m == null && !calibrate) {
            Engine.set { it.copy(phase = Phase.ERROR, message = "load a macro first") }
            stopSelfClean()
            return
        }
        val s = SettingsStore.load(this)
        val wl = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rmc:session")
        wl.acquire(60 * 60 * 1000L)
        wake = wl
        // calibration only needs the screen, an empty macro is fine
        val macro = m ?: app.rmc.macro.Macro("", "", 0f, 0, 240.0, 0, 0, false, false, "", 0, 0, "", emptyList(), emptyList())
        if (s.overlay) {
            val o = Overlay(this)
            overlay = o
            // may ask su for the overlay permission, keep that off the main thread
            kotlin.concurrent.thread { o.show()?.let { err -> notifyText(err); Engine.set { it.copy(message = err) } } }
        }
        // one projection feeds both the 60 fps detection and the recording
        if (projData != null) {
            val pm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
            val proj = runCatching { pm.getMediaProjection(projCode, projData) }.getOrNull()
            if (proj == null) notifyText("screen capture refused, using root screencap")
            else {
                val h = CaptureHub(this, proj)
                val err = h.start()
                if (err != null) { notifyText(err); h.close() } else {
                    hub = h
                    if (s.record && !calibrate) {
                        val r = Recorder(this, proj, h, s.recGameVolume, s.recClickVolume)
                        val rerr = r.start()
                        if (rerr != null) notifyText(rerr) else recorder = r
                    }
                }
            }
        }
        val session = Session(this, s, macro, calibrate, hub, onNotify = { msg -> notifyText(msg) }, onFinished = {
            // a newer session may already own the service
            android.os.Handler(mainLooper).post {
                if (Engine.session == null) {
                    // keep recording a moment after the run so the video doesn't cut on the last click
                    finishExtras(2500)
                    android.os.Handler(mainLooper).postDelayed({ if (Engine.session == null) stopSelfClean() }, 2700)
                }
            }
        })
        Engine.session = session
        Engine.set { it.copy(attempt = 0, fakeDeaths = 0) }
        session.start()
    }

    /** overlay goes at once, the recording after [delayMs] */
    private fun finishExtras(delayMs: Long) {
        overlay?.hide(); overlay = null
        val r = recorder
        val h = hub
        recorder = null
        hub = null
        if (r == null && h == null) return
        val done = Runnable {
            kotlin.concurrent.thread {
                if (r != null) {
                    r.stop()
                    Engine.set { it.copy(message = it.message + "  (saved Movies/RMC/${r.outputName})") }
                }
                h?.close()
            }
        }
        if (delayMs <= 0) done.run() else android.os.Handler(mainLooper).postDelayed(done, delayMs)
    }

    private fun stopSelfClean() {
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        Engine.session?.stop()
        Engine.session = null
        finishExtras(0)
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun startForegroundCompat(n: Notification, projection: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (projection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(NOTIF_ID, n, type)
        } else startForeground(NOTIF_ID, n)
    }

    private fun notifyText(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(text))
    }

    private fun pi(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, RmcService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("RMC")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "start", pi(ACTION_TRIGGER, 1)).build())
            .addAction(Notification.Action.Builder(null, "stop", pi(ACTION_STOP, 2)).build())
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "RMC running", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
        }
    }

    companion object {
        const val CHANNEL = "rmc"
        const val NOTIF_ID = 7
        const val ACTION_ARM = "app.rmc.ARM"
        const val ACTION_CALIBRATE = "app.rmc.CALIBRATE"
        const val ACTION_TRIGGER = "app.rmc.TRIGGER"
        const val ACTION_STOP = "app.rmc.STOP"
        const val EXTRA_PROJ = "proj"
        const val EXTRA_PROJ_CODE = "projCode"

        fun send(ctx: Context, action: String, projCode: Int = 0, projData: Intent? = null) {
            val i = Intent(ctx, RmcService::class.java).setAction(action)
            if (projData != null) i.putExtra(EXTRA_PROJ, projData).putExtra(EXTRA_PROJ_CODE, projCode)
            if (action == ACTION_ARM || action == ACTION_CALIBRATE) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }
}

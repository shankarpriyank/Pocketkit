package app.pocketkit.android.jobs

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.pocketkit.android.MainActivity
import app.pocketkit.android.Notifications
import app.pocketkit.android.R
import app.pocketkit.ui.data.LongJobHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps a long job (video, big PDFs) alive while Pocketkit is in the background, with a progress
 * notification and Cancel, then a "ready" notification. Uses the media-processing type on Android 15+.
 */
class LongJobService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            current?.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        val job = current ?: run { stopSelf(); return START_NOT_STICKY }
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, NOTIFICATION_ID, progressNotification(job, null), type)
        scope.launch {
            combine(job.progress, job.finished) { p, done -> p to done }.collect { (p, done) ->
                if (done) {
                    ServiceCompat.stopForeground(this@LongJobService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    notifyDone(job)
                    current = null
                    stopSelf()
                } else {
                    runCatching { NotificationManagerCompat.from(this@LongJobService).notify(NOTIFICATION_ID, progressNotification(job, p)) }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun progressNotification(job: LongJobHandle, progress: Float?): Notification {
        val cancel = PendingIntent.getService(this, 1, Intent(this, LongJobService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE)
        val percent = progress?.let { (it * 100).toInt() }
        return NotificationCompat.Builder(this, Notifications.CHANNEL_JOBS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (percent != null) "${job.title} · $percent%" else job.title)
            .setContentText(job.subtitle)
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, "Cancel", cancel)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun notifyDone(job: LongJobHandle) {
        val notification = NotificationCompat.Builder(this, Notifications.CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${job.title} is ready")
            .setContentText("${job.subtitle} · tap to see it")
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(DONE_ID, notification) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 41
        private const val DONE_ID = 42
        private const val ACTION_CANCEL = "app.pocketkit.CANCEL_JOB"

        /** One long job at a time; the handle lives in this process. */
        @Volatile private var current: LongJobHandle? = null

        fun start(context: Context, job: LongJobHandle) {
            current = job
            ContextCompat.startForegroundService(context, Intent(context, LongJobService::class.java))
        }
    }
}

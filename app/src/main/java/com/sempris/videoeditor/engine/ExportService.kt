package com.sempris.videoeditor.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.StatFs
import android.util.Log
import com.sempris.videoeditor.MainActivity
import com.sempris.videoeditor.R
import com.sempris.videoeditor.media.MediaStoreSaver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Runs exports in a foreground service with a progress notification, so the phone can sleep or
 * switch apps without killing the job. Each video is written to a temp file first and moved to the
 * gallery only when it is complete.
 */
class ExportService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null
    private lateinit var notifications: NotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            work?.cancel()
            return START_NOT_STICKY
        }
        // Started with startForegroundService: must go to the foreground right away, every time.
        startForeground(NOTIFICATION_ID, progressNotification(0f), foregroundType())
        if (work?.isActive == true) return START_NOT_STICKY
        val running = ExportController.state.value as? ExportState.Running
        if (running == null) {
            finish(null)
            return START_NOT_STICKY
        }
        work = scope.launch { runJob(running.job) }
        return START_NOT_STICKY
    }

    private suspend fun runJob(job: ExportJob) {
        val temps = mutableListOf<File>()
        val saved = mutableListOf<Uri>()
        val total = job.projects.size
        val plans = job.projects.map { ExportPlanner.plan(it) }
        val takesLonger = plans.any { it.takesLonger }
        var shownPercent = -1
        try {
            // Room for the temp file and its copy in the gallery, plus a margin.
            val needed = plans.sumOf { it.estimatedBytes } * 2 + SPACE_MARGIN_BYTES
            if (StatFs(cacheDir.path).availableBytes < needed) {
                fail(job, ExportState.Failed.Reason.NOT_ENOUGH_SPACE)
                return
            }
            val baseName = MediaStoreSaver.newDisplayName()
            job.projects.forEachIndexed { index, project ->
                val report = { p: Float ->
                    val overall = (index + p.coerceIn(0f, 1f)) / total
                    ExportController.update(ExportState.Running(job, overall, takesLonger))
                    // The system drops notifications that update too often: only post whole percents.
                    val percent = (overall * 100).toInt()
                    if (percent != shownPercent) {
                        shownPercent = percent
                        notifications.notify(NOTIFICATION_ID, progressNotification(overall))
                    }
                }
                report(0f)
                val temp = File(cacheDir, "export_${System.currentTimeMillis()}_$index.mp4").also { temps += it }
                var outcome = CompositionBuilder.export(this, project, plans[index], temp.path, report)
                if (outcome is CompositionBuilder.Outcome.Failure &&
                    plans[index].mode != ExportMode.REENCODE &&
                    !CompositionBuilder.isSourceError(outcome.errorCode)
                ) {
                    // A fast copy can fail on unusual files: retry once, re-encoding everything.
                    Log.w(TAG, "Copy export failed (${outcome.message}), retrying with re-encode")
                    ExportController.update(ExportState.Running(job, index.toFloat() / total, takesLonger = true))
                    temp.delete()
                    outcome = CompositionBuilder.export(
                        this, project, ExportPlanner.plan(project, forceReencode = true), temp.path, report,
                    )
                }
                when (outcome) {
                    is CompositionBuilder.Outcome.Failure -> {
                        Log.e(TAG, "Export failed: ${outcome.message} (${outcome.errorCode})")
                        val reason = if (CompositionBuilder.isSourceError(outcome.errorCode)) {
                            ExportState.Failed.Reason.SOURCE_GONE
                        } else {
                            ExportState.Failed.Reason.OTHER
                        }
                        fail(job, reason)
                        return
                    }
                    CompositionBuilder.Outcome.Success -> {
                        val name = if (total == 1) baseName else baseName.replace(".mp4", "_${index + 1}.mp4")
                        val uri = withContext(Dispatchers.IO) { MediaStoreSaver.save(this@ExportService, temp, name) }
                        temp.delete()
                        if (uri == null) {
                            fail(job, ExportState.Failed.Reason.NOT_ENOUGH_SPACE)
                            return
                        }
                        saved += uri
                    }
                }
            }
            ExportController.update(ExportState.Done(job, saved))
            finish(doneNotification())
        } catch (e: CancellationException) {
            // Stopped by the user: back to the editor, nothing was changed.
            ExportController.update(ExportState.Idle)
            finish(null)
            throw e
        } finally {
            temps.forEach { it.delete() }
        }
    }

    private fun fail(job: ExportJob, reason: ExportState.Failed.Reason) {
        ExportController.update(ExportState.Failed(job, reason))
        finish(null)
    }

    private fun finish(finalNotification: Notification?) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (finalNotification != null) notifications.notify(DONE_NOTIFICATION_ID, finalNotification)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun progressNotification(progress: Float): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_movie)
            .setContentTitle(getString(R.string.saving))
            .setProgress(100, (progress * 100).toInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun doneNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle(getString(R.string.done))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()

    companion object {
        const val ACTION_CANCEL = "com.sempris.videoeditor.CANCEL_EXPORT"
        private const val TAG = "ExportService"
        private const val CHANNEL_ID = "export"
        private const val NOTIFICATION_ID = 1
        private const val DONE_NOTIFICATION_ID = 2
        private const val SPACE_MARGIN_BYTES = 50L * 1024 * 1024
    }
}

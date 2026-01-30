package com.samsung.android.contentintelligence.observer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.samsung.android.contentintelligence.MainActivity
import com.samsung.android.contentintelligence.settings.AppPreferences

class FileObserverService : Service() {

    companion object {
        const val ACTION_STOP = "com.samsung.android.contentintelligence.ACTION_STOP"
        private const val CHANNEL_ID = "file_observer_channel"
        private const val NOTIFICATION_ID = 1
        private val OBSERVED_RELATIVE_PATHS = listOf(
            "Download/",
            "Android/media/com.whatsapp/WhatsApp/Media/"
        )
        private const val POLL_INTERVAL_MS = 3000L
    }

    private var contentObserver: ContentObserver? = null
    private var snapshot: Map<Long, FileInfo> = emptyMap()
    private val handler = Handler(Looper.getMainLooper())

    // Tracks changes detected by ContentObserver before the next poll
    private val observerDetectedChanges = mutableListOf<FileChange>()

    private val pollRunnable = object : Runnable {
        override fun run() {
            handlePoll()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    private data class FileInfo(
        val displayName: String,
        val size: Long,
        val dateModified: Long
    )

    private data class FileChange(
        val fileName: String,
        val changeType: ChangeType
    )

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        AppPreferences.init(this)
        snapshot = queryCurrentFiles()

        if (AppPreferences.contentObserverEnabled) {
            registerObserver()
        }
        if (AppPreferences.pollingEnabled) {
            handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        }

        ObserverState.setObserving(true)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        unregisterObserver()
        ObserverState.setObserving(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "File Observer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Monitors file changes"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FileObserverService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Content Intelligence")
            .setContentText("Observing file changes")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop",
                stopIntent
            )
            .build()
    }

    private fun registerObserver() {
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                handleObserverChange()
            }
        }
        contentObserver = observer
        contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            true,
            observer
        )
    }

    private fun unregisterObserver() {
        contentObserver?.let { contentResolver.unregisterContentObserver(it) }
        contentObserver = null
    }

    private fun handleObserverChange() {
        val current = queryCurrentFiles()
        val previous = snapshot
        val changes = diffSnapshots(previous, current)

        if (changes.isNotEmpty()) {
            synchronized(observerDetectedChanges) {
                // Only emit new changes not already detected by a prior observer callback
                val newChanges = changes.filter { change ->
                    observerDetectedChanges.none {
                        it.fileName == change.fileName && it.changeType == change.changeType
                    }
                }
                for (change in newChanges) {
                    ObserverState.addEvent(
                        FileChangeEvent(change.fileName, change.changeType, DetectionSource.CONTENT_OBSERVER)
                    )
                }
                observerDetectedChanges.addAll(newChanges)
            }
            // Do NOT update snapshot — leave it for polling to detect the same changes
        }
    }

    private fun handlePoll() {
        val current = queryCurrentFiles()
        val previous = snapshot
        val changes = diffSnapshots(previous, current)

        val priorObserverChanges: List<FileChange>
        synchronized(observerDetectedChanges) {
            priorObserverChanges = observerDetectedChanges.toList()
            observerDetectedChanges.clear()
        }

        if (changes.isEmpty()) {
            // No new changes from polling — nothing to do
            return
        }

        for (change in changes) {
            val alsoByObserver = priorObserverChanges.any {
                it.fileName == change.fileName && it.changeType == change.changeType
            }
            if (alsoByObserver) {
                // Observer already emitted this event — update it to BOTH
                ObserverState.updateLatestSource(change.fileName, change.changeType, DetectionSource.BOTH)
            } else {
                // Only polling found this
                ObserverState.addEvent(
                    FileChangeEvent(change.fileName, change.changeType, DetectionSource.POLLING)
                )
            }
        }

        snapshot = current
    }

    private fun diffSnapshots(
        previous: Map<Long, FileInfo>,
        current: Map<Long, FileInfo>
    ): List<FileChange> {
        val changes = mutableListOf<FileChange>()

        for ((id, info) in current) {
            if (id !in previous) {
                changes.add(FileChange(info.displayName, ChangeType.CREATED_NEW))
            }
        }

        for ((id, info) in previous) {
            if (id !in current) {
                changes.add(FileChange(info.displayName, ChangeType.DELETED))
            }
        }

        for ((id, info) in current) {
            val old = previous[id] ?: continue
            if (old.displayName != info.displayName) {
                changes.add(FileChange("${old.displayName} -> ${info.displayName}", ChangeType.RENAMED))
            } else if (old.dateModified != info.dateModified || old.size != info.size) {
                changes.add(FileChange(info.displayName, ChangeType.UPDATED))
            }
        }

        return changes
    }

    private fun queryCurrentFiles(): Map<Long, FileInfo> {
        val result = mutableMapOf<Long, FileInfo>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        val selection = OBSERVED_RELATIVE_PATHS.joinToString(" OR ") {
            "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ?"
        }
        val selectionArgs = OBSERVED_RELATIVE_PATHS.map { "$it%" }.toTypedArray()

        contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                result[id] = FileInfo(
                    displayName = cursor.getString(nameCol) ?: "unknown",
                    size = cursor.getLong(sizeCol),
                    dateModified = cursor.getLong(dateCol)
                )
            }
        }
        return result
    }
}

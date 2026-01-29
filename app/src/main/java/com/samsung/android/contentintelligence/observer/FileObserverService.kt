package com.samsung.android.contentintelligence.observer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat

class FileObserverService : Service() {

    companion object {
        private const val TAG = "FileObserverService"
        private const val CHANNEL_ID = "file_observer_channel"
        private const val NOTIFICATION_ID = 1
        private const val OBSERVED_RELATIVE_PATH = "Download/"
        private const val POLL_INTERVAL_MS = 3000L
    }

    private var contentObserver: ContentObserver? = null
    private var snapshot: Map<Long, FileInfo> = emptyMap()
    private val pollHandler = Handler(Looper.getMainLooper())
    private val pollRunnable = object : Runnable {
        override fun run() {
            Log.d(TAG, "Poll tick")
            handleChange()
            pollHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    private data class FileInfo(
        val displayName: String,
        val size: Long,
        val dateModified: Long,
        val relativePath: String
    )

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        snapshot = queryCurrentFiles()
        Log.d(TAG, "Initial snapshot: ${snapshot.size} files")
        snapshot.forEach { (id, info) ->
            Log.d(TAG, "  [$id] ${info.displayName} (size=${info.size}, modified=${info.dateModified}, path=${info.relativePath})")
        }
        registerObserver()
        startPolling()
        ObserverState.setObserving(true)
        Log.d(TAG, "Observer registered, polling started, service started")
        return START_STICKY
    }

    override fun onDestroy() {
        stopPolling()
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
            description = "Monitors Quick Share downloads folder"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Content Intelligence")
            .setContentText("Observing Quick Share downloads")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setOngoing(true)
            .build()
    }

    private fun registerObserver() {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                Log.d(TAG, "onChange triggered — selfChange=$selfChange, uri=$uri")
                handleChange()
            }
        }
        contentObserver = observer
        contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            true,
            observer
        )
    }

    private fun startPolling() {
        pollHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        Log.d(TAG, "Polling started with interval ${POLL_INTERVAL_MS}ms")
    }

    private fun stopPolling() {
        pollHandler.removeCallbacks(pollRunnable)
        Log.d(TAG, "Polling stopped")
    }

    private fun unregisterObserver() {
        contentObserver?.let { contentResolver.unregisterContentObserver(it) }
        contentObserver = null
    }

    private fun handleChange() {
        val current = queryCurrentFiles()
        val previous = snapshot
        Log.d(TAG, "handleChange — previous=${previous.size} files, current=${current.size} files")

        // Detect CREATED_NEW
        for ((id, info) in current) {
            if (id !in previous) {
                Log.d(TAG, "CREATED_NEW: ${info.displayName} (path=${info.relativePath}, size=${info.size})")
                ObserverState.addEvent(
                    FileChangeEvent(info.displayName, ChangeType.CREATED_NEW)
                )
            }
        }

        // Detect DELETED
        for ((id, info) in previous) {
            if (id !in current) {
                Log.d(TAG, "DELETED: ${info.displayName} (path=${info.relativePath})")
                ObserverState.addEvent(
                    FileChangeEvent(info.displayName, ChangeType.DELETED)
                )
            }
        }

        // Detect RENAMED and UPDATED
        for ((id, info) in current) {
            val old = previous[id] ?: continue
            if (old.displayName != info.displayName) {
                Log.d(TAG, "RENAMED: ${old.displayName} -> ${info.displayName} (path=${info.relativePath})")
                ObserverState.addEvent(
                    FileChangeEvent(
                        "${old.displayName} -> ${info.displayName}",
                        ChangeType.RENAMED
                    )
                )
            } else if (old.dateModified != info.dateModified || old.size != info.size) {
                Log.d(TAG, "UPDATED: ${info.displayName} (path=${info.relativePath}, oldSize=${old.size} -> newSize=${info.size})")
                ObserverState.addEvent(
                    FileChangeEvent(info.displayName, ChangeType.UPDATED)
                )
            }
        }

        snapshot = current
    }

    private fun queryCurrentFiles(): Map<Long, FileInfo> {
        val result = mutableMapOf<Long, FileInfo>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.RELATIVE_PATH
        )
        val selection = "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$OBSERVED_RELATIVE_PATH%")

        Log.d(TAG, "Querying files with RELATIVE_PATH LIKE '${OBSERVED_RELATIVE_PATH}%'")

        contentResolver.query(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            Log.d(TAG, "Query returned ${cursor.count} rows")
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.RELATIVE_PATH)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val relativePath = cursor.getString(pathCol) ?: ""
                result[id] = FileInfo(
                    displayName = cursor.getString(nameCol) ?: "unknown",
                    size = cursor.getLong(sizeCol),
                    dateModified = cursor.getLong(dateCol),
                    relativePath = relativePath
                )
            }
        } ?: Log.w(TAG, "Query returned null cursor")
        return result
    }
}

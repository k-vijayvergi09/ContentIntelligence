package com.samsung.android.contentintelligence.observer

enum class ChangeType {
    CREATED_NEW,
    RENAMED,
    UPDATED,
    DELETED
}

enum class DetectionSource {
    CONTENT_OBSERVER,
    POLLING,
    BOTH
}

data class FileChangeEvent(
    val fileName: String,
    val changeType: ChangeType,
    val detectionSource: DetectionSource,
    val timestamp: Long = System.currentTimeMillis()
)

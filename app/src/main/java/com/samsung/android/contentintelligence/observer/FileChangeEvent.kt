package com.samsung.android.contentintelligence.observer

enum class ChangeType {
    CREATED_NEW,
    RENAMED,
    UPDATED,
    DELETED
}

data class FileChangeEvent(
    val fileName: String,
    val changeType: ChangeType,
    val timestamp: Long = System.currentTimeMillis()
)

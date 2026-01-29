package com.samsung.android.contentintelligence.observer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ObserverState {

    private val _isObserving = MutableStateFlow(false)
    val isObserving: StateFlow<Boolean> = _isObserving.asStateFlow()

    private val _events = MutableStateFlow<List<FileChangeEvent>>(emptyList())
    val events: StateFlow<List<FileChangeEvent>> = _events.asStateFlow()

    fun setObserving(observing: Boolean) {
        _isObserving.value = observing
    }

    fun addEvent(event: FileChangeEvent) {
        _events.value = listOf(event) + _events.value
    }

    fun updateLatestSource(fileName: String, changeType: ChangeType, newSource: DetectionSource) {
        _events.value = _events.value.map { event ->
            if (event.fileName == fileName && event.changeType == changeType && event.detectionSource != newSource) {
                event.copy(detectionSource = newSource)
            } else {
                event
            }
        }
    }

    fun clearEvents() {
        _events.value = emptyList()
    }
}

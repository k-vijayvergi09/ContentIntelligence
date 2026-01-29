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

    fun clearEvents() {
        _events.value = emptyList()
    }
}

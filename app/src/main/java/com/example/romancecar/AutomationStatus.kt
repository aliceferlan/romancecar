package com.example.romancecar

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AutomationStatus {
    private const val TAG = "AutomationStatus"
    private const val MAX_LOG = 20

    private val _current = MutableStateFlow("待機中")
    val current: StateFlow<String> = _current.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    fun update(message: String) {
        Log.d(TAG, message)
        _current.value = message
        _log.value = (_log.value + message).takeLast(MAX_LOG)
    }

    fun reset() {
        _current.value = "待機中"
        _log.value = emptyList()
    }
}

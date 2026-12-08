package com.ming.tftmeta.ocr

import com.ming.tftmeta.model.GameSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide bridge between the capture service, the UI and the overlay. */
object GameStateBus {

    private val _snapshot = MutableStateFlow(GameSnapshot())
    val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    private val _captureRunning = MutableStateFlow(false)
    val captureRunning: StateFlow<Boolean> = _captureRunning.asStateFlow()

    private val _shopReadEnabled = MutableStateFlow(true)
    val shopReadEnabled: StateFlow<Boolean> = _shopReadEnabled.asStateFlow()

    private val _augmentReadEnabled = MutableStateFlow(true)
    val augmentReadEnabled: StateFlow<Boolean> = _augmentReadEnabled.asStateFlow()

    private val _quickScanRequested = MutableStateFlow(0L)
    val quickScanRequested: StateFlow<Long> = _quickScanRequested.asStateFlow()

    fun post(snapshot: GameSnapshot) {
        _snapshot.value = snapshot
    }

    fun setRunning(running: Boolean) {
        _captureRunning.value = running
    }

    fun setShopRead(enabled: Boolean) {
        _shopReadEnabled.value = enabled
    }

    fun setAugmentRead(enabled: Boolean) {
        _augmentReadEnabled.value = enabled
    }

    fun requestQuickScan() {
        _quickScanRequested.value = System.currentTimeMillis()
    }
}

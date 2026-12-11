package com.ming.tftmeta.ocr

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Process-wide bridge between the capture service, the UI and the overlay. */
object GameStateBus {

    private const val PREFS = "tft_match_history"
    private const val KEY = "records"
    private const val DEDUPE_MS = 90_000L
    private const val MAX_RECORDS = 50

    private val _snapshot = MutableStateFlow(GameSnapshot())
    val snapshot: StateFlow<GameSnapshot> = _snapshot.asStateFlow()

    private val _captureRunning = MutableStateFlow(false)
    val captureRunning: StateFlow<Boolean> = _captureRunning.asStateFlow()

    private val _augmentReadEnabled = MutableStateFlow(true)
    val augmentReadEnabled: StateFlow<Boolean> = _augmentReadEnabled.asStateFlow()

    private val _quickScanRequested = MutableStateFlow(0L)
    val quickScanRequested: StateFlow<Long> = _quickScanRequested.asStateFlow()

    private val _matchHistory = MutableStateFlow<List<MatchRecord>>(emptyList())
    val matchHistory: StateFlow<List<MatchRecord>> = _matchHistory.asStateFlow()

    private var historyContext: Context? = null

    fun initHistory(context: Context) {
        historyContext = context.applicationContext
        if (_matchHistory.value.isNotEmpty()) return
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        }.getOrNull() ?: return
        _matchHistory.value = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                MatchRecord(o.optInt("p"), o.optLong("t"))
            }.filter { it.placement in 1..8 && it.atMillis > 0 }.take(MAX_RECORDS)
        }.getOrDefault(emptyList())
    }

    fun post(snapshot: GameSnapshot) {
        _snapshot.value = snapshot
        val placement = snapshot.endPlacement ?: return
        val now = snapshot.capturedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
        val last = _matchHistory.value.firstOrNull()
        // The end screen stays up for many scans; record it once.
        if (last != null && kotlin.math.abs(now - last.atMillis) < DEDUPE_MS) return
        _matchHistory.value = listOf(MatchRecord(placement, now)) + _matchHistory.value
        persistHistory()
    }

    fun clearHistory() {
        _matchHistory.value = emptyList()
        persistHistory()
    }

    private fun persistHistory() {
        val ctx = historyContext ?: return
        runCatching {
            val arr = JSONArray()
            _matchHistory.value.take(MAX_RECORDS).forEach { rec ->
                arr.put(JSONObject().put("p", rec.placement).put("t", rec.atMillis))
            }
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        }
    }

    fun setRunning(running: Boolean) {
        _captureRunning.value = running
    }

    fun setAugmentRead(enabled: Boolean) {
        _augmentReadEnabled.value = enabled
    }

    fun requestQuickScan() {
        _quickScanRequested.value = System.currentTimeMillis()
    }
}

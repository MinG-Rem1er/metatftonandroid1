package com.ming.tftmeta.util

/**
 * Process-wide foreground flag of the companion UI.
 * The screen-capture loop pauses OCR while the user is inside our own app:
 * scanning our own lists can fake an augment screen and wastes battery.
 */
object AppVisibility {
    @Volatile
    var activityResumed: Boolean = false
}

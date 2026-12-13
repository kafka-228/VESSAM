package com.vessam.music.playback

import androidx.datastore.preferences.core.intPreferencesKey

internal const val MAX_CROSSFADE_SECONDS = 12
internal val crossfadeSecondsKey = intPreferencesKey("crossfade_seconds")

internal fun overlapMillis(configured: Long, current: Long, next: Long): Long =
    minOf(configured, current / 2, next / 2).coerceAtLeast(0)

internal fun fadeProgress(played: Long, duration: Long): Float =
    if (duration <= 0) 1f else (played.toDouble() / duration).coerceIn(0.0, 1.0).toFloat()

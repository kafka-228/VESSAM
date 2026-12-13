package com.vessam.music.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

internal object SleepTimerCommand {
    private const val SECONDS = "seconds"
    val command = SessionCommand("com.vessam.music.SLEEP_TIMER", Bundle.EMPTY)

    fun arguments(seconds: Int) = Bundle().apply { putInt(SECONDS, seconds) }

    fun seconds(args: Bundle) = args.getInt(SECONDS, -1)
}

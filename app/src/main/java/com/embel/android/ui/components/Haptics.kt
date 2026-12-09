package com.embel.android.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * The moments the app answers with a haptic. They mark the few things worth feeling: a choice
 * made, something sent, Embel's answer arriving, a thing done or failed. Plain navigation,
 * scrolling and typing stay silent, so the taps keep their meaning.
 *
 * The iPhone and iPad app has the same list (`Design/Haptics.swift`); keep the two in step.
 */
enum class Haptic {
    /** A choice ticked, unticked or switched: an option, a thumb, Copy. */
    Selection,

    /** Something sent on its way: a message, an answer. */
    Send,

    /** Embel's reply arrived while the conversation was open. */
    Arrived,

    /** Something finished and was saved: a style, a purchase, a restored project. */
    Success,

    /** Something could not be done; the screen says what. */
    Failure,
}

/**
 * Plays the app's haptics through the window's view, so the system's "Touch feedback" setting
 * decides whether anything is felt, and no vibration permission is needed.
 */
class Haptics(private val view: View) {
    /** Call it in the same action that changes what is on screen, so the tap and the change land together. */
    fun play(event: Haptic) {
        view.performHapticFeedback(
            when (event) {
                Haptic.Selection -> HapticFeedbackConstants.CLOCK_TICK
                Haptic.Send -> HapticFeedbackConstants.VIRTUAL_KEY
                Haptic.Arrived -> HapticFeedbackConstants.CONTEXT_CLICK
                // Confirm and Reject came with Android 11; before it, the nearest older ones.
                Haptic.Success -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
                Haptic.Failure -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            },
        )
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}

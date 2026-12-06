package com.moaningfrog.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.moaningfrog.audio.MicLevelMeter

/**
 * A mic meter that runs only while this screen is on screen and the app is in the
 * foreground. Leaving the screen or backgrounding the app releases the mic.
 */
@Composable
fun rememberMicMeter(enabled: Boolean): MicLevelMeter {
    val context = LocalContext.current.applicationContext
    val meter = remember { MicLevelMeter(context) }
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(owner, enabled) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (enabled) meter.start(scope)
                Lifecycle.Event.ON_PAUSE -> meter.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        if (enabled && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) meter.start(scope)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            meter.stop()
        }
    }
    return meter
}

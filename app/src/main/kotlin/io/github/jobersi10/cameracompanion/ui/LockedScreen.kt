package io.github.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R

/** Lies over everything and takes every touch, so that a pocket or a sleeve changes nothing. */
@Composable
fun LockedScreen(onUnlock: () -> Unit) {
    // Back would leave the live view, so it does nothing here.
    BackHandler { }
    var isHeld by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(isHeld) {
        if (!isHeld) return@LaunchedEffect progress.snapTo(0f)
        progress.animateTo(1f, tween(HOLD_MILLIS, easing = LinearEasing))
        onUnlock()
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture { awaitPointerEvent().changes.forEach { it.consume() } }
        },
        Alignment.BottomCenter,
    ) {
        Column(
            Modifier.padding(bottom = 64.dp).background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.large).padding(20.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            val label = stringResource(R.string.unlock)
            Box(
                Modifier.size(72.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown().consume()
                            isHeld = true
                            waitForUpOrCancellation()
                            isHeld = false
                        }
                    }
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                        onClick { onUnlock(); true }
                    },
                Alignment.Center,
            ) {
                CircularProgressIndicator({ progress.value }, Modifier.fillMaxSize(), MaterialTheme.colorScheme.onPrimary)
                Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private const val HOLD_MILLIS = 900

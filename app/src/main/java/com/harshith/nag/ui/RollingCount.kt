package com.harshith.nag.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle

/**
 * A number that rolls up when it grows and down when it shrinks, like an odometer.
 * Screen readers hear only the final value.
 */
@Composable
fun RollingCount(n: Int, style: TextStyle, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = n,
        modifier = modifier.clearAndSetSemantics { contentDescription = "$n" },
        transitionSpec = {
            if (targetState > initialState) {
                (slideInVertically(tween(220)) { it } + fadeIn(tween(220))) togetherWith
                    (slideOutVertically(tween(220)) { -it } + fadeOut(tween(160)))
            } else {
                (slideInVertically(tween(220)) { -it } + fadeIn(tween(220))) togetherWith
                    (slideOutVertically(tween(220)) { it } + fadeOut(tween(160)))
            } using SizeTransform(clip = true)
        },
        label = "roll",
    ) { Text("$it", style = style) }
}

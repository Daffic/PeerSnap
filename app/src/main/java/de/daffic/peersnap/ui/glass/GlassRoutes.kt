package de.daffic.peersnap.ui.glass

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Ein gemeinsamer Glas-Hintergrund für alle Screens. Beim Wechsel von [target] gleiten nur [body] und [overlay]
 * (Inhalt und Leisten) ineinander, der Hintergrund steht fest und scheint nie durch (kein weißes Aufblitzen).
 * `null` = Hauptbildschirm, sonst z. B. die ID des geöffneten Chats.
 */
@Composable
fun <T : Any> GlassRoutes(
    target: T?,
    modifier: Modifier = Modifier,
    body: @Composable BoxScope.(T?) -> Unit,
    overlay: @Composable BoxScope.(T?) -> Unit,
) {
    GlassHost(
        modifier = modifier,
        body = { RouteSwitch(target) { t -> Box(Modifier.fillMaxSize()) { body(t) } } },
        overlay = { RouteSwitch(target) { t -> Box(Modifier.fillMaxSize()) { overlay(t) } } },
    )
}

@Composable
private fun <T : Any> RouteSwitch(target: T?, content: @Composable (T?) -> Unit) {
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            val spec = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
            val fade = spring<Float>(stiffness = Spring.StiffnessMedium)
            val forward = initialState == null && targetState != null
            val backward = initialState != null && targetState == null
            val t: ContentTransform = when {
                // Tiefer hinein: neuer Screen schiebt von rechts, der alte weicht leicht nach links zurück.
                forward -> (slideInHorizontally(spec) { it } togetherWith (slideOutHorizontally(spec) { -it / 3 } + fadeOut(fade)))
                backward -> ((slideInHorizontally(spec) { -it / 3 } + fadeIn(fade)) togetherWith slideOutHorizontally(spec) { it })
                else -> fadeIn(fade) togetherWith fadeOut(fade)
            }
            t.using(SizeTransform(clip = false))
        },
        label = "route",
    ) { content(it) }
}

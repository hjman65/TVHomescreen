package com.tvhomescreen.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * One motion language for the whole launcher: the same curves and timings everywhere, so
 * things feel like they belong together. Android's "Animation scale" developer setting
 * speeds these up or turns them off.
 */
object Motion {
    /** Things arriving: quick start, long gentle settle. */
    val EnterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Things leaving: they speed up and get out of the way. */
    val ExitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    /** Things moving from one place to another on screen. */
    val MoveEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    const val Short = 180
    const val Medium = 320
    const val Long = 450
    /** Delay between items that arrive one after another. */
    const val Stagger = 45

    fun <T> enter(duration: Int = Medium, delay: Int = 0): FiniteAnimationSpec<T> = tween(duration, delay, EnterEasing)
    fun <T> exit(duration: Int = Short): FiniteAnimationSpec<T> = tween(duration, 0, ExitEasing)
    fun <T> move(duration: Int = Medium): FiniteAnimationSpec<T> = tween(duration, 0, MoveEasing)
    /** Soft spring for focus and selection changes. */
    fun <T> soft(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

    /** Pages that go deeper slide in from the right; going back slides them in from the left. */
    fun <S> AnimatedContentTransitionScope<S>.pageTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return (slideInHorizontally(enter(Medium)) { it / 5 * dir } + fadeIn(enter(Medium))) togetherWith
            (slideOutHorizontally(exit(Short)) { -it / 8 * dir } + fadeOut(exit(Short)))
    }

    /** How long a whole page takes to slide across. */
    const val Page = 500

    /**
     * One page pushes the other off: the new one slides in from off the edge while the old one
     * slides out the other side, together, on the same curve. Use inside a clipped container.
     */
    fun <S> AnimatedContentTransitionScope<S>.pushTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return slideInHorizontally(move(Page)) { it * dir } togetherWith slideOutHorizontally(move(Page)) { -it * dir }
    }

    /** Headings that go with a pushed page: they glide a quarter of their width and cross-fade. */
    fun <S> AnimatedContentTransitionScope<S>.glideTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return (slideInHorizontally(move(Page)) { it / 4 * dir } + fadeIn(tween(260, 140, LinearEasing))) togetherWith
            (slideOutHorizontally(tween(120, 0, LinearEasing)) { -it / 16 * dir } + fadeOut(tween(120, 0, LinearEasing)))
    }

    /** Pictures and previews at the bottom of a screen: the old one sinks away first, then the new one rises from below the screen. */
    fun <S> AnimatedContentTransitionScope<S>.riseTransform(): ContentTransform =
        (slideInVertically(tween(Page, 200, MoveEasing)) { it * 2 } + fadeIn(tween(250, 200, LinearEasing))) togetherWith
            (slideOutVertically(tween(300, 0, ExitEasing)) { it * 2 } + fadeOut(tween(160, 140, LinearEasing)))

    /** A gentle cross-fade with a slight zoom, for swapping whole screens. */
    fun <S> AnimatedContentTransitionScope<S>.screenTransform(): ContentTransform =
        (fadeIn(enter(Long, delay = 60)) + scaleIn(enter(Long, delay = 60), initialScale = 0.97f)) togetherWith
            (fadeOut(exit(Short)) + scaleOut(exit(Short), targetScale = 1.02f))

    /** Small text and values changing in place: the new one rises in. */
    fun <S> AnimatedContentTransitionScope<S>.valueTransform(): ContentTransform =
        (slideInVertically(enter(Short)) { it / 2 } + fadeIn(enter(Short))) togetherWith
            (slideOutVertically(exit(120)) { -it / 2 } + fadeOut(exit(120)))
}

/**
 * Plays once when this first appears: fades in while rising [rise] dp, after [delayMs].
 * Use with an index times [Motion.Stagger] to bring a list in one item after another.
 */
fun Modifier.entrance(delayMs: Int = 0, rise: Float = 24f, fromScale: Float = 1f, shiftX: Float = 0f, fade: Boolean = true): Modifier =
    composed {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, Motion.enter(Motion.Long, delayMs)) }
        graphicsLayer {
            val p = progress.value
            if (fade) alpha = p
            translationY = (1f - p) * rise.dp.toPx()
            translationX = (1f - p) * shiftX.dp.toPx()
            val s = fromScale + (1f - fromScale) * p
            scaleX = s
            scaleY = s
        }
    }

/**
 * The frame for a dialog's content: it grows in from [origin] and fades, and when the
 * dialog is dismissed (Back, or calling the given dismiss) it shrinks and fades away
 * before [onDismiss] runs.
 */
class DialogMotion internal constructor(
    internal val progress: Animatable<Float, *>,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val onDismiss: () -> Unit,
) {
    private var leaving = false

    /** Animates out, then calls the real dismiss. */
    fun dismiss() {
        if (leaving) return
        leaving = true
        scope.launch {
            progress.animateTo(0f, Motion.exit(Motion.Short))
            onDismiss()
        }
    }
}

@Composable
fun rememberDialogMotion(onDismiss: () -> Unit): DialogMotion {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val motion = remember { DialogMotion(progress, scope, onDismiss) }
    LaunchedEffect(Unit) { progress.animateTo(1f, Motion.enter(Motion.Medium)) }
    return motion
}

fun Modifier.dialogMotion(
    motion: DialogMotion,
    fromScale: Float = 0.92f,
    origin: TransformOrigin = TransformOrigin.Center,
    slideX: Float = 0f,
): Modifier = graphicsLayer {
    val p = motion.progress.value
    alpha = p
    transformOrigin = origin
    val s = fromScale + (1f - fromScale) * p
    scaleX = s
    scaleY = s
    translationX = (1f - p) * slideX.dp.toPx()
}

/** Size changes (a row growing a subtitle, a list getting longer) glide instead of jumping. */
fun Modifier.smoothSize(): Modifier =
    animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))

/**
 * A background (wallpaper or weather sky) that fades into the next one when it changes. The new
 * one fades in over the old, which stays until it's covered, so there's no dark dip halfway.
 */
@Composable
fun FadingBackground(brush: Brush, modifier: Modifier = Modifier, durationMs: Int = 700) {
    AnimatedContent(
        brush,
        modifier,
        transitionSpec = { fadeIn(tween(durationMs, easing = LinearEasing)) togetherWith ExitTransition.KeepUntilTransitionsFinished },
        label = "background",
    ) { Box(Modifier.fillMaxSize().background(it)) }
}

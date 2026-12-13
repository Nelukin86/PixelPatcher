package com.pixelpatcher.core.designsystem.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.unit.IntOffset

/**
 * Material 3 Expressive motion-scheme transitions for top-level Fade Through
 * and sequential Horizontal Shared Axis flows (Onboarding / Wizards).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object PixelMotionTransitions {

    fun fadeThroughEnter(motionScheme: MotionScheme): EnterTransition {
        val effectsSpec: FiniteAnimationSpec<Float> = motionScheme.defaultEffectsSpec()
        val spatialSpec: FiniteAnimationSpec<Float> = motionScheme.defaultSpatialSpec()
        return fadeIn(animationSpec = effectsSpec) + scaleIn(
            initialScale = 0.94f,
            animationSpec = spatialSpec
        )
    }

    fun fadeThroughExit(motionScheme: MotionScheme): ExitTransition {
        val effectsSpec: FiniteAnimationSpec<Float> = motionScheme.fastEffectsSpec()
        return fadeOut(animationSpec = effectsSpec)
    }

    fun fadeThrough(motionScheme: MotionScheme): ContentTransform =
        fadeThroughEnter(motionScheme) togetherWith fadeThroughExit(motionScheme)

    fun horizontalSharedAxis(
        motionScheme: MotionScheme,
        forward: Boolean
    ): ContentTransform {
        val spatialIntSpec: FiniteAnimationSpec<IntOffset> = motionScheme.defaultSpatialSpec()
        val effectsSpec: FiniteAnimationSpec<Float> = motionScheme.defaultEffectsSpec()
        val fastEffectsSpec: FiniteAnimationSpec<Float> = motionScheme.fastEffectsSpec()
        val direction = if (forward) 1 else -1

        val enter = slideInHorizontally(
            animationSpec = spatialIntSpec,
            initialOffsetX = { fullWidth -> (fullWidth * 0.22f * direction).toInt() }
        ) + fadeIn(animationSpec = effectsSpec)

        val exit = slideOutHorizontally(
            animationSpec = spatialIntSpec,
            targetOffsetX = { fullWidth -> (-fullWidth * 0.22f * direction).toInt() }
        ) + fadeOut(animationSpec = fastEffectsSpec)

        return enter togetherWith exit
    }
}

/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lightweight, GPU-friendly motion tokens designed to stay fluid on both
 * high-refresh displays and low-end / low-RAM Android devices while respecting
 * the system "Remove animations" setting.
 */
object CryndalMotion {
    val EmphasizedDecel = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val EmphasizedAccel = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val FastOutSlowIn = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)

    @Volatile
    private var cachedLowRam: Boolean? = null

    fun isLowRamDevice(context: Context): Boolean {
        cachedLowRam?.let { return it }
        val result = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.isLowRamDevice == true
        } catch (_: Throwable) {
            false
        }
        cachedLowRam = result
        return result
    }

    fun isReducedMotion(context: Context): Boolean = try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    } catch (_: Throwable) {
        false
    }

    fun durationMs(context: Context, baseMs: Int): Int {
        if (isReducedMotion(context)) return 0
        return if (isLowRamDevice(context)) (baseMs * 0.72f).toInt().coerceAtLeast(80) else baseMs
    }

    fun navEnter(reduced: Boolean, lowRam: Boolean): EnterTransition {
        if (reduced) return EnterTransition.None
        val ms = if (lowRam) 150 else 210
        return slideInHorizontally(tween(ms, easing = EmphasizedDecel)) { it / 8 } +
            fadeIn(tween((ms * 0.85f).toInt(), easing = EmphasizedDecel))
    }

    fun navExit(reduced: Boolean, lowRam: Boolean): ExitTransition {
        if (reduced) return ExitTransition.None
        val ms = if (lowRam) 120 else 160
        return slideOutHorizontally(tween(ms, easing = EmphasizedAccel)) { -it / 14 } +
            fadeOut(tween(ms, easing = EmphasizedAccel))
    }

    fun navPopEnter(reduced: Boolean, lowRam: Boolean): EnterTransition {
        if (reduced) return EnterTransition.None
        val ms = if (lowRam) 130 else 180
        return slideInHorizontally(tween(ms, easing = EmphasizedDecel)) { -it / 14 } +
            fadeIn(tween(ms, easing = EmphasizedDecel))
    }

    fun navPopExit(reduced: Boolean, lowRam: Boolean): ExitTransition {
        if (reduced) return ExitTransition.None
        val ms = if (lowRam) 130 else 180
        return slideOutHorizontally(tween(ms, easing = EmphasizedAccel)) { it / 8 } +
            fadeOut(tween(ms, easing = EmphasizedAccel))
    }

    fun bannerEnter(reduced: Boolean, lowRam: Boolean): EnterTransition {
        if (reduced) return EnterTransition.None
        val ms = if (lowRam) 140 else 200
        return slideInVertically(tween(ms, easing = EmphasizedDecel)) { it / 2 } +
            fadeIn(tween((ms * 0.85f).toInt(), easing = EmphasizedDecel))
    }

    fun bannerExit(reduced: Boolean, lowRam: Boolean): ExitTransition {
        if (reduced) return ExitTransition.None
        val ms = if (lowRam) 110 else 150
        return slideOutVertically(tween(ms, easing = EmphasizedAccel)) { it / 2 } +
            fadeOut(tween(ms, easing = EmphasizedAccel))
    }

    fun overlayScaleEnter(reduced: Boolean, lowRam: Boolean): EnterTransition {
        if (reduced) return EnterTransition.None
        val ms = if (lowRam) 140 else 190
        return scaleIn(
            initialScale = 0.94f,
            animationSpec = tween(ms, easing = EmphasizedDecel)
        ) + fadeIn(tween((ms * 0.85f).toInt(), easing = EmphasizedDecel))
    }

    fun overlayScaleExit(reduced: Boolean, lowRam: Boolean): ExitTransition {
        if (reduced) return ExitTransition.None
        val ms = if (lowRam) 110 else 150
        return scaleOut(
            targetScale = 0.95f,
            animationSpec = tween(ms, easing = EmphasizedAccel)
        ) + fadeOut(tween(ms, easing = EmphasizedAccel))
    }

    fun modalSlideEnter(reduced: Boolean, lowRam: Boolean): EnterTransition {
        if (reduced) return EnterTransition.None
        val ms = if (lowRam) 160 else 220
        return slideInVertically(tween(ms, easing = EmphasizedDecel)) { it / 6 } +
            fadeIn(tween((ms * 0.8f).toInt(), easing = EmphasizedDecel))
    }

    fun modalSlideExit(reduced: Boolean, lowRam: Boolean): ExitTransition {
        if (reduced) return ExitTransition.None
        val ms = if (lowRam) 120 else 170
        return slideOutVertically(tween(ms, easing = EmphasizedAccel)) { it / 6 } +
            fadeOut(tween(ms, easing = EmphasizedAccel))
    }

    fun itemPlacementSpec() = spring<IntOffset>(
        stiffness = Spring.StiffnessMediumLow,
        dampingRatio = 0.86f
    )
}

@Composable
fun rememberMotionPrefs(): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    return remember(context) {
        CryndalMotion.isReducedMotion(context) to CryndalMotion.isLowRamDevice(context)
    }
}

/**
 * Pure GPU-layer press scale micro-interaction. Never triggers relayout or
 * child recomposition, keeping touch feedback crisp even on budget hardware.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    targetScale: Float = 0.94f
): Modifier {
    val (reduced, _) = rememberMotionPrefs()
    if (reduced || !enabled) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle, low-overhead end-of-list indicator that gently reveals when the user
 * scrolls to the bottom of a populated list.
 */
@Composable
fun ListEndFooter(
    itemCount: Int,
    label: String? = null,
    modifier: Modifier = Modifier
) {
    if (itemCount < 4) return
    val (reduced, lowRam) = rememberMotionPrefs()
    var revealed by remember(itemCount) { mutableStateOf(reduced) }
    LaunchedEffect(itemCount, reduced) {
        if (!reduced) revealed = true
    }
    val cs = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = revealed,
        enter = if (reduced) EnterTransition.None else fadeIn(
            tween(if (lowRam) 140 else 220, easing = CryndalMotion.EmphasizedDecel)
        ) + scaleIn(
            initialScale = 0.92f,
            animationSpec = tween(if (lowRam) 140 else 220, easing = CryndalMotion.EmphasizedDecel)
        ),
        exit = ExitTransition.None,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp, start = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = cs.outlineVariant.copy(alpha = 0.45f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(cs.primary.copy(alpha = 0.55f))
                )
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = cs.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(cs.primary.copy(alpha = 0.55f))
                )
            }
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = cs.outlineVariant.copy(alpha = 0.45f)
            )
        }
    }
}

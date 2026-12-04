/*
 * MIT License
 * Copyright (c) 2026 Petal Browser
 *
 * Hardware-accelerated liquid displacement ripple effect using AGSL
 * (RuntimeShader and RenderEffect) for action confirmations and unlock feedback.
 */

package com.vythera.vyxelapps.store

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.annotation.RequiresApi
import com.vythera.vyxelapps.R
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.ref.WeakReference

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LiquidRippleEffect(view: View) {

    private val viewRef = WeakReference(view)
    private val shader: RuntimeShader
    private var animator: ValueAnimator? = null
    private var safetyClear: Runnable? = null

    /** Removes the runtime-shader effect from the view no matter how the animation ended. */
    private fun clearEffect() {
        val view = viewRef.get() ?: return
        safetyClear?.let { view.removeCallbacks(it) }
        try {
            view.setRenderEffect(null)
            view.invalidate()
        } catch (ignored: Throwable) {}
    }

    init {
        val shaderCode = loadShaderSource(view.context)
        shader = RuntimeShader(shaderCode)
    }

    private fun loadShaderSource(context: Context): String {
        return context.resources.openRawResource(R.raw.vyxel_launch_ripple).use { stream ->
            BufferedReader(InputStreamReader(stream)).readText()
        }
    }

    fun cancel() { animator?.cancel(); clearEffect() }

    fun animate(cx: Float, cy: Float, durationSec: Float = 1.8f) {
        val view = viewRef.get() ?: return
        val displayMetrics = view.resources.displayMetrics
        val density = displayMetrics.density

        val width = view.width.toFloat().takeIf { it > 0 } ?: displayMetrics.widthPixels.toFloat()
        val height = view.height.toFloat().takeIf { it > 0 } ?: displayMetrics.heightPixels.toFloat()

        val amplitude = 32f * density
        val frequency = 12f
        val decay = 4.5f
        val speed = 1400f * density

        shader.setFloatUniform("uResolution", width, height)
        shader.setFloatUniform("uOrigin", cx, cy)
        shader.setFloatUniform("uAmplitude", amplitude)
        shader.setFloatUniform("uFrequency", frequency)
        shader.setFloatUniform("uDecay", decay)
        shader.setFloatUniform("uSpeed", speed)

        animator?.cancel()
        safetyClear?.let { view.removeCallbacks(it) }
        animator = ValueAnimator.ofFloat(0f, durationSec).apply {
            duration = (durationSec * 1000f).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val time = anim.animatedValue as Float
                shader.setFloatUniform("uTime", time)
                try {
                    val effect = RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
                    view.setRenderEffect(effect)
                    view.invalidate()
                } catch (ignored: Exception) {}
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    clearEffect()
                }
                override fun onAnimationCancel(animation: Animator) {
                    clearEffect()
                }
            })
            start()
        }
        // Safety net: if the animator is ever paused/never finishes (app backgrounded, window
        // recreated mid-launch), the effect is still removed so the UI can't stay blank.
        safetyClear = Runnable { clearEffect() }.also {
            view.postDelayed(it, (durationSec * 1000f).toLong() + 600L)
        }
    }

}

/** API-neutral entry point; only the shader implementation requires Android 13. */
object LiquidRippleLauncher {
        @JvmStatic
        @JvmOverloads
        fun trigger(view: View?, cx: Float? = null, cy: Float? = null, durationSec: Float = 1.8f) {
            if (view == null || !ValueAnimator.areAnimatorsEnabled()) return
            val targetView = view.rootView ?: view
            val originX = cx ?: (targetView.width.toFloat().takeIf { it > 0 } ?: targetView.resources.displayMetrics.widthPixels.toFloat()) / 2f
            val originY = cy ?: (targetView.height.toFloat().takeIf { it > 0 } ?: targetView.resources.displayMetrics.heightPixels.toFloat()) / 2f

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    var effect = targetView.getTag(R.id.vyxel_launch_ripple_tag) as? LiquidRippleEffect
                    if (effect == null) {
                        effect = LiquidRippleEffect(targetView)
                        targetView.setTag(R.id.vyxel_launch_ripple_tag, effect)
                    }
                    effect.animate(originX, originY, durationSec)
                    return
                } catch (ignored: Throwable) {
                    // Fallback to overlay animation if AGSL runtime shader fails
                }
            }

            // Fallback for pre-Tiramisu or devices where AGSL fails
            triggerFallbackRipple(targetView, originX, originY, (durationSec * 1000f).toLong().coerceIn(600L, 1600L))
        }

        private fun triggerFallbackRipple(targetView: View, originX: Float, originY: Float, animDurationMs: Long) {
            val context = targetView.context ?: return
            val parentGroup = targetView as? android.view.ViewGroup
                ?: (targetView.parent as? android.view.ViewGroup) ?: return

            // Create a temporary canvas overlay view for an expanding liquid-style ring ripple
            val rippleOverlay = object : View(context) {
                var currentRadius = 0f
                var currentAlpha = 1f
                private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 14f * context.resources.displayMetrics.density
                    color = androidx.core.content.ContextCompat.getColor(context, R.color.accent_purple)
                }

                override fun onDraw(canvas: android.graphics.Canvas) {
                    super.onDraw(canvas)
                    if (currentRadius > 0f && currentAlpha > 0f) {
                        paint.alpha = (currentAlpha * 255).toInt().coerceIn(0, 255)
                        canvas.drawCircle(originX, originY, currentRadius, paint)
                    }
                }
            }

            val maxRadius = kotlin.math.hypot(
                kotlin.math.max(originX, targetView.width - originX).toDouble(),
                kotlin.math.max(originY, targetView.height - originY).toDouble()
            ).toFloat().coerceAtLeast(300f)

            rippleOverlay.layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )

            try {
                parentGroup.addView(rippleOverlay)
                val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = animDurationMs
                    interpolator = android.view.animation.DecelerateInterpolator()
                    addUpdateListener { va ->
                        val fraction = va.animatedValue as Float
                        rippleOverlay.currentRadius = fraction * maxRadius
                        rippleOverlay.currentAlpha = 1f - fraction
                        rippleOverlay.invalidate()
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            try {
                                parentGroup.removeView(rippleOverlay)
                            } catch (ignored: Throwable) {}
                        }
                    })
                }
                animator.start()
            } catch (ignored: Throwable) {}
        }
    }

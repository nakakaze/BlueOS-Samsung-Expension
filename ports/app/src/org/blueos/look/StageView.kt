/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.look

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import org.blueos.arona.AronaTouch
import org.blueos.arona.AronaView
import org.blueos.arona.BlueOSMotion
import org.blueos.arona.Character
import org.blueos.arona.ReplyChip

/** Blue-chan on a BlueOS sky: she looks at the finger, likes pats, answers taps and feels tilt, shakes and falls. */
class StageView(context: Context, private val muted: () -> Boolean) : FrameLayout(context), BlueOSMotion.Listener {
    private val sky = Paint()
    private val glow = Paint()
    val arona = AronaView(context).apply { character = Character.BLUECHAN }
    private val chip = ReplyChip(context)
    private val touch = AronaTouch(arona, { this }, chip, muted = muted)
    private var motion: (() -> Unit)? = null

    init {
        setWillNotDraw(false)
        addView(arona, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        arona.tilt = { BlueOSMotion.tilt }
    }

    override fun onMeasure(w: Int, h: Int) {
        val height = MeasureSpec.getSize(h)
        (arona.layoutParams as LayoutParams).apply {
            this.height = height * 50 / 100
            bottomMargin = height * 14 / 100                 // above the dock and the app's buttons
        }
        super.onMeasure(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w == 0 || h == 0) return
        val c = colors(context)
        sky.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), c, null, Shader.TileMode.CLAMP)
        glow.shader = RadialGradient(w / 2f, h * 0.55f, w * 0.75f, 0x55FFFFFF.takeUnless { dark(context) } ?: 0x332D7BFF,
            0, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPaint(sky)
        canvas.drawPaint(glow)
    }

    /** Wallpaper or activity (not) visible: hidden, nothing is drawn and no sensor runs. */
    fun show(on: Boolean) {
        visibility = if (on) VISIBLE else INVISIBLE
        if (on && motion == null) motion = BlueOSMotion.acquire(context, this)
        if (!on) {
            motion?.invoke()
            motion = null
            touch.cancelInteraction()
            touch.cancelSpeech()
        }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val local = MotionEvent.obtain(e).apply { offsetLocation(-arona.left.toFloat(), -arona.top.toFloat()) }
        val hers = touch.onTouch(local)
        local.recycle()
        if (!hers) touch.gaze(e.actionMasked, e.rawX, e.rawY)
        return true
    }

    override fun onShake() = arona.dizzy()
    override fun onFall() = arona.startle()

    companion object {
        fun dark(context: Context) = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        fun colors(context: Context): IntArray =
            if (dark(context)) intArrayOf(0xFF071022.toInt(), 0xFF10264F.toInt(), 0xFF1F4C93.toInt())
            else intArrayOf(0xFF4FA3F7.toInt(), 0xFF9CCBFF.toInt(), 0xFFE9F4FF.toInt())
    }
}

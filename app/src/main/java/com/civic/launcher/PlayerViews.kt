package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.view.*
import java.util.Locale
import kotlin.math.roundToLong

/** Position is authoritative on the phone. Only send a seek on release. */
class Timeline(c: Context, var accent: Int, private val interactive: Boolean) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var current: MediaBridge.Track? = null
    private var preview: Long? = null
    private val scale = resources.displayMetrics.widthPixels / 800f
    private val inset = 49f * scale
    private fun time(ms: Long): String = String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60)
    fun bind(t: MediaBridge.Track) {
        if (current?.generation != t.generation || !t.seekable) cancelTouch()
        current = t
        visibility = if (t.duration > 0 && t.position >= 0) VISIBLE else GONE
        contentDescription = "Track progress " + time(t.position.coerceAtLeast(0)) + " of " + time(t.duration)
        invalidate()
    }
    override fun onDraw(c: Canvas) {
        val t = current ?: return
        if (t.duration <= 0 || width <= 2 * inset) return
        val value = preview ?: t.position
        val y = height / 2f
        val end = width - inset
        val x = inset + (end - inset) * value / t.duration
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 5f * scale
        paint.color = 0x40ffffff
        c.drawLine(inset,y,end,y,paint)
        paint.color = accent
        c.drawLine(inset,y,x,y,paint)
        if (interactive && t.seekable) c.drawCircle(x,y,(if (preview == null) 6f else 9f)*scale,paint)
        paint.color = Color.WHITE
        paint.textSize = (if (height > 58*scale) 16f else 13f) * scale
        paint.textAlign = Paint.Align.LEFT
        c.drawText(time(value),0f,y+4f*scale,paint)
        paint.textAlign = Paint.Align.RIGHT
        c.drawText(time(t.duration),width.toFloat(),y+4f*scale,paint)
    }
    private fun cancelTouch() {
        if (preview != null) parent?.requestDisallowInterceptTouchEvent(false)
        preview = null
        invalidate()
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val t = current ?: return false
        if (!interactive || !t.seekable || width <= 2 * inset) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_CANCEL -> { cancelTouch(); return true }
            else -> if (preview == null) return false
        }
        val value = (((event.x - inset)/(width - 2 * inset)).coerceIn(0f,1f) * t.duration).roundToLong()
        preview = value
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            CompanionLink.seekTo(t.generation, value)
            cancelTouch()
            performClick()
        }
        invalidate()
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}

class Transport(c: Context, private val direction: Int, var accent: Int, action: () -> Unit) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val triangle = Path()
    var playing = false
        set(value) { field = value; describe(); invalidate() }
    private fun describe() {
        contentDescription = when { direction < 0 -> "Previous"; direction > 0 -> "Next"; playing -> "Pause"; else -> "Play" }
    }
    init { describe(); isFocusable = true; setOnClickListener { action() } }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onDraw(c: Canvas) {
        val main = direction == 0
        c.translate(width/2f,height/2f)
        val u = minOf(width,height)/48f
        c.scale(if (direction < 0) -u else u,u)
        paint.color = if (main) accent else 0x16ffffff
        c.drawCircle(0f,0f,if (isPressed || isFocused) 17f else if (main) 23f else 19f,paint)
        paint.color = if (main) Color.BLACK else Color.WHITE
        if (main && playing) {
            c.drawRect(-7f,-9f,-2f,9f,paint)
            c.drawRect(2f,-9f,7f,9f,paint)
        } else {
            triangle.reset()
            triangle.moveTo(-7f,-10f)
            triangle.lineTo(if (main) 10f else 6f,0f)
            triangle.lineTo(-7f,10f)
            triangle.close()
            c.drawPath(triangle,paint)
            if (!main) c.drawRect(6f,-9f,9f,9f,paint)
        }
    }
}

package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.*
import com.civic.shared.Motion
import kotlin.math.abs

/** Dashboard artwork and a parked, drag-controlled orthographic turntable. */
class StudioCar(c: Context, private val mode: DisplayMode) : View(c) {
    private val art = BitmapFactory.decodeResource(resources,mode.artwork,
        BitmapFactory.Options().apply { inScaled = false })
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val texture = BitmapShader(art,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    private val transform = Matrix()
    private val source = Rect()
    private val target = RectF(0f,0f,480f,220f)
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private var sheet: Bitmap? = null
    private var origin = 0f
    private var down = 0f
    private var dragging = false
    private var orbit: Float? = null
    private var rate = 0f
    private var last = 0L
    private var phase = 0f
    private var updated = 0L
    var expanded = false
        set(value) {
            field = value
            if (!value) reset()
            invalidate()
        }

    fun reset() {
        orbit = null
        dragging = false
        sheet = null
        invalidate()
    }

    fun speed(kmh: Float?) {
        updated = SystemClock.elapsedRealtime()
        rate = Motion.degreesPerSecond(kmh)
        if (rate > 0 && orbit != null) reset()
        if (rate == 0f) last = 0
        invalidate()
    }

    init { contentDescription = mode.title + ". Expand and swipe while parked to rotate." }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (expanded && rate == 0f) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    down = event.x
                    origin = orbit ?: 60f
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - down) > slop || dragging) {
                        if (!dragging) {
                            cancelLongPress()
                            isPressed = false
                            dragging = true
                        }
                        orbit = origin + (event.x - down) * 360f / width.coerceAtLeast(1)
                        invalidate()
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    dragging = false
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.elapsedRealtime()
        if (now - updated > 3500L) { rate = 0f; last = 0 }
        val spin = orbit
        val h = if (spin == null) art.height.toFloat() else 220f
        val fit = minOf(width / 480f, height / h)
        canvas.save()
        canvas.translate((width - 480f * fit)/2f,(height - h * fit)/2f)
        canvas.scale(fit,fit)
        if (spin == null) {
            canvas.drawBitmap(art,null,artBounds,ink)
            if (rate > 0f) {
                if (last > 0) phase = (phase - rate * (now-last).coerceAtMost(110L)/1000f) % 360f
                last = now
                when (mode) {
                    DisplayMode.CIVIC -> { rim(canvas,221f,179f,24f,35f); rim(canvas,432f,166f,17f,29f) }
                    DisplayMode.RACE -> { rim(canvas,231f,175f,23f,35f); rim(canvas,438f,158f,15f,31f) }
                    DisplayMode.PORSCHE -> { rim(canvas,247f,159f,28f,39f); rim(canvas,445f,137f,19f,32f) }
                }
                postInvalidateDelayed(62L)
            }
        } else {
            val bitmap = sheet ?: BitmapFactory.decodeResource(resources,when(mode) {
                DisplayMode.RACE -> R.drawable.studio_race
                DisplayMode.CIVIC -> R.drawable.studio_civic
                DisplayMode.PORSCHE -> R.drawable.studio_spyder
            },BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }).also { sheet = it }
            val f = Motion.frame(spin)
            val n = Motion.cell(f)
            source.set(0,0,480,220)
            source.offset(n%4*480,n/4*220)
            if (f > 18) canvas.scale(-1f,1f,240f,110f)
            canvas.drawBitmap(bitmap,source,target,ink)
        }
        canvas.restore()
    }
    private val artBounds = RectF(0f,0f,480f,art.height.toFloat())
    private val oval = RectF()
    private fun rim(canvas: Canvas,x: Float,y: Float,rx: Float,ry: Float) {
        transform.setScale(ry/rx,1f,x,y)
        transform.postRotate(phase,x,y)
        transform.postScale(rx/ry,1f,x,y)
        texture.setLocalMatrix(transform)
        ink.shader = texture
        oval.set(x-rx,y-ry,x+rx,y+ry)
        canvas.drawOval(oval,ink)
        ink.shader = null
    }
}

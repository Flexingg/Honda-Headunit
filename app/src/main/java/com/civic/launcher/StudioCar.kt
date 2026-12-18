package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.*
import com.civic.shared.Motion


/** Single original view. Only the elliptical wheel faces rotate. */
class StudioCar(c: Context, private val mode: DisplayMode) : View(c) {
    private val art = BitmapFactory.decodeResource(resources,mode.artwork,
        BitmapFactory.Options().apply { inScaled = false })
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val texture = BitmapShader(art,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    private val transform = Matrix()
    private var rate = 0f
    private var last = 0L
    private var phase = 0f
    private var updated = 0L
    init { contentDescription = mode.title }
    fun speed(kmh: Float?) {
        updated = SystemClock.elapsedRealtime()
        rate = Motion.degreesPerSecond(kmh)
        if (rate == 0f) last = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.elapsedRealtime()
        if (now - updated > 3500L) { rate = 0f; last = 0 }
        val h = art.height.toFloat()
        val fit = minOf(width / 480f, height / h)
        canvas.save()
        canvas.translate((width - 480f * fit)/2f,(height - h * fit)/2f)
        canvas.scale(fit,fit)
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

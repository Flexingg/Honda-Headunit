package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.widget.TextView
import kotlin.math.*

/** Album-led color, with a fixed dark surface behind the controls. */
class Sleeve(c: Context, private val fallback: Int, expand: () -> Unit) : ViewGroup(c) {
    private val u = min(resources.displayMetrics.widthPixels/800f, resources.displayMetrics.heightPixels/480f)
    private fun label(bold: Boolean) = TextView(context).apply {
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setTextColor(if (bold) Color.WHITE else 0xffd4dce9.toInt())
        includeFontPadding = false
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    private val song = label(true)
    private val artist = label(false)
    private val play = Transport(c,0,fallback) { MediaBridge.playPause(c) }
    private val prev = Transport(c,-1,fallback) { MediaBridge.prev(c) }
    private val next = Transport(c,1,fallback) { MediaBridge.next(c) }
    private val bar = Timeline(c,fallback,true)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val strip = RectF()
    private val cover = RectF()
    private val bounds = RectF()
    private val halo = RectF()
    private var bands=ByteArray(0)
    fun spectrum(values:ByteArray) {
        if(!values.contentEquals(bands)) { bands=values; invalidate() }
    }
    private var accent = fallback
    val tone get()=accent
    private var bitmap: Bitmap? = null
    private var art: BitmapShader? = null
    private var wash: Shader? = null
    private var shade: Shader? = null
    private var full = false
    private var compact = false
    private var statusX = 0f
    private var statusY = 0f
    private var showStatus = false
    init {
        setWillNotDraw(false)
        setOnClickListener { expand() }
        for (v in listOf(song,artist,bar,prev,play,next)) addView(v)
    }

    private var ribbon=false
    fun format(large: Boolean, stacked: Boolean, horizontal:Boolean=false) {
        ribbon=horizontal
        full = large
        compact = stacked
        song.maxLines = if (stacked) 1 else 2
        artist.maxLines = 1
        song.setTextSize(TypedValue.COMPLEX_UNIT_PX,u * (if (large) 33 else if (stacked) 19 else 22))
        artist.setTextSize(TypedValue.COMPLEX_UNIT_PX,u * (if (large) 21 else if (stacked) 15 else 16))
        requestLayout()
        invalidate()
    }
    fun bind(t: MediaBridge.Track) {
        if (song.text.toString()!=t.title) song.text = t.title
        if (artist.text.toString()!=t.artist) artist.text = t.artist
        if (play.playing != t.playing) { play.playing = t.playing; invalidate() }
        bar.bind(t)
        if (bitmap !== t.art) {
            bitmap = t.art
            accent = bitmap?.let { com.civic.shared.albumAccent(it,fallback) } ?: fallback
            play.accent = accent
            bar.accent = accent
            art = bitmap?.let { BitmapShader(it,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP) }
            gradients()
            invalidate()
        }
    }
    private fun gradients() {
        if (cover.width() <= 0) return
        wash = RadialGradient(cover.centerX(),cover.centerY(),width*.85f,
            intArrayOf(Color.rgb(Color.red(accent)/2,Color.green(accent)/2,Color.blue(accent)/2),
                0xff182030.toInt(),0xff090d17.toInt()),floatArrayOf(0f,.62f,1f),Shader.TileMode.CLAMP)
        shade = LinearGradient(cover.left,cover.top,cover.right,cover.bottom,
            accent,0xff111932.toInt(),Shader.TileMode.CLAMP)
        bitmap?.let {
            val s = cover.width()/min(it.width,it.height)
            art?.setLocalMatrix(Matrix().apply {
                setScale(s,s)
                postTranslate(cover.centerX()-it.width*s/2,cover.centerY()-it.height*s/2)
            })
        }
    }
    private fun place(v: View,x: Float,y: Float,w: Float,h: Float) {
        val width = max(1,w.roundToInt())
        val height = max(1,h.roundToInt())
        v.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY))
        v.layout(x.roundToInt(),y.roundToInt(),x.roundToInt()+width,y.roundToInt()+height)
    }
    override fun onLayout(changed: Boolean,l: Int,t: Int,r: Int,b: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        bounds.set(0f,0f,w,h)
        if(ribbon) {
            val edge=min(h-18*u,86*u)
            val x=14*u
            val y=(h-edge)/2
            cover.set(x,y,x+edge,y+edge)
            halo.set(cover)
            halo.inset(-u,-u)
            showStatus=false
            val left=cover.right+13*u
            val keys=min(w*.35f,174*u)
            val keyStart=w-keys-9*u
            val space=(keyStart-left-6*u).coerceAtLeast(1f)
            val base=if(bar.visibility==GONE) h else h-38*u
            place(song,left,base/2-21*u,space,25*u)
            place(artist,left,base/2+5*u,space,20*u)
            place(prev,keyStart,1*u,keys/3,base)
            place(play,keyStart+keys/3,1*u,keys/3,base)
            place(next,keyStart+keys*2/3,1*u,keys/3,base)
            place(bar,left,base,w-left-12*u,h-base)
            gradients()
            return
        }
        val pad = u*(if (full) 32 else 14)
        val keys = min(h*.33f,u*(if (full) 82 else if (compact) 50 else 64))
        val end = h - keys - (if (full) 40 else if (compact) 5 else 15)*u
        val seek = if (bar.visibility == GONE) 0f else min(h*.27f,u*(if (full) 68 else if (compact) 42 else 54))
        val top = end - seek
        val edge = if (full) min(h-2*pad,w*.418f) else min(top*.80f,w*(if (compact) .195f else .34f))
        val y = ((if (full) h else top)-edge)/2
        cover.set(pad,y,pad+edge,y+edge)
        halo.set(cover)
        halo.inset(-u,-u)
        val tx = cover.right + u*(if (full) 34 else 13)
        val left = if (full) tx else pad
        val span = w-pad-left
        val line = if (full) 40f*u else if (compact) 23f*u else 27f*u
        val two = !compact && song.paint.measureText(song.text.toString()) > w-pad-tx
        val block = min(top - line,song.textSize * (if (two) 2.55f else 1.32f)).coerceAtLeast(1f)
        showStatus = !compact && top >= block + line + 44*u
        val start = max(0f,(top-block-line+(if (showStatus) 32f*u else 0f))/2f)
        statusX = tx
        statusY = start - 15f*u
        place(song,tx,start,w-pad-tx,block)
        place(artist,tx,start+block,w-pad-tx,min(line,top-start-block))
        place(bar,left,top,span,seek)
        val slot = span/3
        place(prev,left,end,slot,keys)
        place(play,left+slot,end,slot,keys)
        place(next,left+slot*2,end,slot,keys)
        gradients()
    }
    override fun onDraw(c: Canvas) {
        val rad = (if (full) 24 else 16)*u
        val corner = min(rad,cover.width()*.16f)
        if(ribbon) {
            brush.shader=null
            brush.color=0x65182c42
        } else brush.shader = wash
        c.drawRoundRect(bounds,rad,rad,brush)
        brush.shader = null
        brush.color = 0x55ffffff
        c.drawRoundRect(halo,corner,corner,brush)
        brush.color = Color.WHITE
        brush.shader = art ?: shade
        c.drawRoundRect(cover,corner,corner,brush)
        brush.shader = null
        if (art == null) {
            val x = cover.centerX()
            val y = cover.centerY()
            val s = cover.width()
            brush.color = 0xff0e1420.toInt()
            c.drawCircle(x,y,s*.41f,brush)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = s*.009f
            brush.color = 0x35ffffff
            for (i in 5..9) c.drawCircle(x,y,s*.04f*i,brush)
            brush.style = Paint.Style.FILL
            brush.color = accent
            c.drawCircle(x,y,s*.155f,brush)
            brush.color = Color.BLACK
            c.drawCircle(x,y,s*.027f,brush)
        }
        if (full && bands.size==16) {
            brush.color=accent
            val right=width-32*u
            val base=height-14*u
            val slot=(right-statusX)/46
            for(i in 0..45) {
                val k=i/3
                val a=bands[k].toInt()
                val b=bands[min(15,k+1)].toInt()
                val level=(a+(b-a)*(i%3)/3f).coerceIn(0f,100f)
                val x=statusX+i*slot
                strip.set(x,base-(3+level*.16f)*u,x+slot*.56f,base)
                c.drawRoundRect(strip,slot*.28f,slot*.28f,brush)
            }
        }
        if (showStatus) {
            brush.color = accent
            brush.typeface = Typeface.DEFAULT_BOLD
            brush.textSize = (if (full) 14 else 11)*u
            for (i in 0..3) {
                val x = statusX + i*5*u
                val h = if (!play.playing) 3 else when(i) { 0->7; 1->14; 2->10; else->5 }
                c.drawRect(x,statusY-h*u,x+3*u,statusY,brush)
            }
            c.drawText(if (play.playing) "NOW PLAYING" else "PAUSED",statusX+28*u,statusY,brush)
        }
    }
}

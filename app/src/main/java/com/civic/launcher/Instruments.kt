package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.view.View
import android.os.SystemClock
import java.util.Calendar
import kotlin.math.*

class Instruments(c:Context):View(c) {
    var accent=0xff65ceff.toInt()
    var speed="--"
    var unit="mph"
    var left="--"
    var leftLabel="PHONE %"
    var right="--"
    var rightLabel="ROUTE %"
    var source=""
    var raceRpm:Int?=null
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER; typeface=Typeface.DEFAULT_BOLD }
    private val bounds=RectF()
    override fun onDraw(canvas:Canvas) {
        canvas.translate(width*.5f,height*.5f)
        val u=min(width/744f,height/330f)
        canvas.scale(u,u)
        fun dial(x:Float,r:Float,label:String,value:String,limit:Float,main:Boolean=false) {
            canvas.save()
            canvas.translate(x,0f)
            p.style=Paint.Style.FILL
            p.color=0xf009101c.toInt()
            canvas.drawCircle(0f,0f,r,p)
            p.style=Paint.Style.STROKE
            p.strokeWidth=1.5f
            p.color=0xff48617b.toInt()
            canvas.drawCircle(0f,0f,r,p)
            val edge=r-9
            bounds.set(-edge,-edge,edge,edge)
            p.strokeWidth=7f
            p.strokeCap=Paint.Cap.ROUND
            p.color=0xff23354b.toInt()
            canvas.drawArc(bounds,138f,264f,false,p)
            p.color=accent
            val tach=if(main) raceRpm else null
            val fraction=if(tach!=null) tach/8000f else value.trim().toFloatOrNull()?.div(limit)
            fraction?.let { v ->
                canvas.drawArc(bounds,138f,264f*v.coerceIn(0f,1f),false,p)
            }
            canvas.save()
            canvas.rotate(228f)
            for(i in 0..32) {
                p.color=if(i%4==0) Color.WHITE else 0xff56708a.toInt()
                p.strokeWidth=if(i%4==0) 3f else 1.65f
                canvas.drawLine(0f,16-r,0f,(if(i%4==0) 29f else 21f)-r,p)
                canvas.rotate(8.25f)
            }
            canvas.restore()
            p.style=Paint.Style.FILL
            p.textSize=if(main) 81f else if(value.length>=5) 34f else 40f
            p.color=Color.WHITE
            canvas.drawText(value,0f,r*.14f,p)
            p.color=accent
            p.textSize=if(main) 22f else 16f
            canvas.drawText(label,0f,r*.42f,p)
            if(main) {
                p.textSize=15f
                p.color=0xffb4ccdf.toInt()
                if(tach!=null) {
                    p.textSize=19f
                    p.color=Color.WHITE
                    canvas.drawText("$tach RPM",0f,95f,p)
                } else canvas.drawText(source.take(20),0f,100f,p)
            }
            canvas.restore()
        }
        if(left.isNotBlank()) dial(-257f,103f,leftLabel,left,100f)
        dial(257f,103f,rightLabel,right,if(rightLabel=="RPM") 8000f else 100f)
        dial(0f,146f,unit,speed,if(unit.contains("mph")) 120f else 200f,true)
    }
}

class Horizon(c:Context):View(c) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val ridge=Path()
    private var weather=""
    private var stamp=""
    fun refresh() {
        val cal=Calendar.getInstance()
        val hour=cal.get(Calendar.HOUR_OF_DAY)
        val season=(cal.get(Calendar.MONTH)+1)%12/3
        val sky=CompanionLink.drive.weather.substringAfter("°F","").trim()
        val key="$hour/$season/$sky"
        if(key==stamp)return
        stamp=key
        weather=sky
        val horizon=when {
            sky.contains("Rain") || sky.contains("storm") -> 0xff234463
            sky.contains("Snow") || sky.contains("Fog") -> 0xff52677b
            hour in 6..7 || hour in 17..18 -> 0xff894343
            hour !in 8..16 -> 0xff142449
            else -> longArrayOf(0xff295281,0xff15555a,0xff105998,0xff674636)[season]
        }
        background=android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff040a15.toInt(),horizon.toInt(),0xff050917.toInt()))
        invalidate()
    }
    override fun onDraw(c:Canvas) {
        val w=width.toFloat()
        val h=height.toFloat()
        // Two continuous silhouettes with a low vanishing point behind the car.
        for(layer in 0..1) {
            ridge.rewind()
            ridge.moveTo(0f,h)
            ridge.lineTo(0f,h*(.45f+.13f*layer))
            ridge.cubicTo(.23f*w,h*(.36f+.36f*layer),.38f*w,.71f*h,.65f*w,h*(.54f+.12f*layer))
            ridge.cubicTo(.8f*w,.57f*h,.87f*w,h*(.34f+.24f*layer),w,h*(.42f+.14f*layer))
            ridge.lineTo(w,h)
            ridge.close()
            p.color=if(layer==0) 0x57040c20 else 0x99040915.toInt()
            c.drawPath(ridge,p)
        }
        if(!weather.contains("Snow") && !weather.contains("Rain")) return
        p.color=0x5fbfdefe
        for(i in 0..47) {
            val x=w*(i*31%53)/53
            val y=h*(i*61%97)/210
            if(weather.contains("Rain")) c.drawLine(x,y,x-3,y+10,p)
            else c.drawCircle(x,y,if(weather.contains("Snow")) 2.3f else 1f,p)
        }
    }
}

class Welcome(c:Context,private val mode:DisplayMode): View(c) {
    private val begin=SystemClock.uptimeMillis()
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private val circle=RectF(-160f,-148f,160f,172f)
    override fun onDraw(c:Canvas) {
        val ms=SystemClock.uptimeMillis()-begin
        if(ms>1320L) { visibility=GONE; return }
        alpha=((1320-ms)/320f).coerceIn(0f,1f)
        c.drawColor(0xff02060e.toInt())
        c.translate(width/2f,height/2f)
        val u=min(width/800f,height/480f)
        c.scale(u,u)
        val start=(ms/520f).coerceAtMost(1f)
        p.color=mode.accent
        p.style=Paint.Style.STROKE
        p.strokeWidth=3f
        c.drawArc(circle,135f,270f*start,false,p)
        for(d in listOf(-1f,1f)) {
            c.save()
            c.scale(d,1f)
            path.reset()
            path.moveTo(199f,4f)
            path.lineTo(240f,4f)
            path.lineTo(240+100*start,-16f)
            p.strokeWidth=16f
            p.color=(mode.accent and 0xffffff) or 0x40222222
            c.drawPath(path,p)
            p.strokeWidth=4f
            p.color=Color.WHITE
            c.drawPath(path,p)
            c.restore()
        }
        p.textAlign=Paint.Align.CENTER
        p.style=Paint.Style.FILL
        p.textSize=24f
        p.typeface=Typeface.DEFAULT_BOLD
        c.drawText(mode.badge,0f,9f,p)
        postInvalidateDelayed(32)
    }
}

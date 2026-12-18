package com.civic.companion

import android.app.*
import android.graphics.*
import android.view.View
import android.widget.*
import org.json.JSONArray
import kotlin.math.*

/** North-up local projection. The line and speed graph share a time cursor. */
class Replay(a: Activity, array:JSONArray):View(a) {
    private val data=List(array.length()) { array.getJSONArray(it) }
    private val anchor=data.first()
    private val x=data.map { (it.getDouble(1)-anchor.getDouble(1))*111320*cos(Math.toRadians(anchor.getDouble(0))) }
    private val y=data.map { (anchor.getDouble(0)-it.getDouble(0))*111320 }
    private val midX=(x.maxOrNull()!!+x.minOrNull()!!)/2
    private val midY=(y.maxOrNull()!!+y.minOrNull()!!)/2
    private val span=max(80.0,max(x.maxOrNull()!!-x.minOrNull()!!, y.maxOrNull()!!-y.minOrNull()!!))
    private val total=data.last().getInt(2).coerceAtLeast(1)
    private val maximum=data.maxOf { it.getInt(3) }.coerceAtLeast(10)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val map=Path()
    private val graph=Path()
    private fun px(i:Int)=160+((x[i]-midX)*268/span).toFloat()
    private fun py(i:Int)=163+((y[i]-midY)*268/span).toFloat()
    private fun tx(i:Int)=18+284f*data[i].getInt(2)/total
    private fun ty(i:Int)=390-62f*data[i].getInt(3)/maximum
    private var index=0
    init {
        for(i in data.indices) {
            if(i==0 || data[i].getBoolean(4)) { map.moveTo(px(i),py(i)); graph.moveTo(tx(i),ty(i)) }
            else { map.lineTo(px(i),py(i)); graph.lineTo(tx(i),ty(i)) }
        }
    }
    override fun onDraw(c:Canvas) {
        c.drawColor(0xff091324.toInt())
        val unit=min(width/320f,height/408f)
        c.translate((width-320*unit)/2f,(height-408*unit)/2f)
        c.scale(unit,unit)
        paint.color=0xff1a2c43.toInt()
        for(i in 1..9) {
            c.drawLine(i*32f,24f,i*32f,302f,paint)
            c.drawLine(12f,i*32f,308f,i*32f,paint)
        }
        paint.style=Paint.Style.STROKE
        paint.strokeWidth=2.4f
        paint.color=0xff65d4ff.toInt()
        c.drawPath(map,paint); c.drawPath(graph,paint)
        paint.style=Paint.Style.FILL
        paint.color=0xff75fbc7.toInt()
        c.drawCircle(px(0),py(0),4f,paint)
        paint.color=0xffffbe75.toInt()
        c.drawCircle(px(data.lastIndex),py(data.lastIndex),4f,paint)
        paint.color=Color.WHITE
        c.drawCircle(px(index),py(index),6f,paint)
        c.drawCircle(tx(index),ty(index),4f,paint)
        val sec=data[index].getInt(2)
        paint.textSize=14f
        c.drawText("N ↑    Route   ·   grid "+(span*32/268).roundToInt()+" m",14f,18f,paint)
        c.drawText("Speed   "+data[index].getInt(3)+" mph    ·    %d:%02d".format(sec/60,sec%60),15f,318f,paint)
    }
    companion object {
        fun open(a:Activity,points:JSONArray) {
            val panel=LinearLayout(a).apply { orientation=LinearLayout.VERTICAL }
            val view=Replay(a,points)
            val seek=SeekBar(a).apply { max=view.data.lastIndex }
            val play=Button(a).apply { text="Replay" }
            val timer=object:Runnable {
                override fun run() {
                    if(seek.progress<seek.max) {
                        seek.progress+=max(1,seek.max/300)
                        play.postDelayed(this,64)
                    } else play.text="Replay"
                }
            }
            seek.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s:SeekBar,v:Int,user:Boolean) { view.index=v; view.invalidate() }
                override fun onStartTrackingTouch(s:SeekBar) { play.removeCallbacks(timer); play.text="Replay" }
                override fun onStopTrackingTouch(s:SeekBar) {}
            })
            play.setOnClickListener {
                if(play.text=="Pause") { play.removeCallbacks(timer); play.text="Replay" }
                else { if(seek.progress==seek.max) seek.progress=0; play.text="Pause"; play.post(timer) }
            }
            panel.addView(view,-1,(a.resources.displayMetrics.heightPixels*.52f).toInt())
            panel.addView(seek,-1,-2)
            panel.addView(play,-1,-2)
            AlertDialog.Builder(a).setView(panel).setPositiveButton("Close",null).setOnDismissListener { play.removeCallbacks(timer) }.show()
        }
    }
}

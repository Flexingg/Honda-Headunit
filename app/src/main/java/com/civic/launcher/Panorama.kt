package com.civic.launcher

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import android.util.TypedValue
import com.civic.shared.Dashboard
import kotlin.math.roundToInt

/** Coordinates share one 800 x 480 stage. The full screen panels reuse the same car and player. */
class Panorama(c:Context,mode:DisplayMode,carTap:()->Unit,hud:()->Unit,
    routeTap:()->Unit,trip:()->Unit,style:()->Unit,openMusic:()->Unit,
    maps:()->Unit,phone:()->Unit,apps:()->Unit,more:()->Unit):ViewGroup(c) {
    private class Slot(val child:View,var x:Int,var y:Int,var w:Int,var h:Int)
    private val slots=ArrayList<Slot>()
    private val unit=minOf(resources.displayMetrics.widthPixels/800f,resources.displayMetrics.heightPixels/480f)
    private val ice=0xffacdafa.toInt()
    private val pale=0xffd4e3f3.toInt()
    private fun <T:View> put(v:T,x:Int,y:Int,w:Int,h:Int):T {
        slots.add(Slot(v,x,y,w,h))
        addView(v)
        return v
    }
    private fun title(size:Int,color:Int=-1,face:Typeface=MEDIUM)=context.text(face=face).apply {
        includeFontPadding=false
        gravity=Gravity.CENTER_VERTICAL
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_PX,size*unit)
        setShadowLayer(4f,0f,1f,0xbb040812.toInt())
    }
    private val sky=put(ImageView(c).apply {
        scaleType=ImageView.ScaleType.FIT_XY
        setImageResource(R.drawable.blue_hour)
        if(mode==DisplayMode.RACE) setColorFilter(0x52000918,PorterDuff.Mode.SRC_ATOP)
    },0,0,800,480)
    val carHost=put(FrameLayout(c).apply {
        contentDescription="Expand vehicle"
        setOnClickListener { carTap() }
        setOnLongClickListener { hud(); true }
    },22,111,432,216)
    private val model=put(title(17,mode.accent).apply {
        text=mode.badge
        setOnClickListener { style() }
        contentDescription=mode.title+" • change mode"
    },27,4,231,48)
    private val speed=title(48).wrap()
    private val units=title(17,pale).apply { setPadding((10*unit).roundToInt(),(16*unit).roundToInt(),0,0) }.wrap()
    private val velocity=put(context.row(speed,units,gravity=Gravity.CENTER_VERTICAL),26,44,196,58)
    private val source=put(title(14,pale).apply { gravity=Gravity.END or Gravity.CENTER_VERTICAL },226,335,228,24)
    private val details=put(title(15),27,335,195,24)
    private val time=put(title(75,-1,LIGHT),492,43,289,91)
    private val day=put(title(17,pale,Typeface.DEFAULT),495,132,284,30)
    private val temperature=put(title(24),673,56,110,38)
    private val conditions=put(title(14,pale),673,91,110,34)
    private val summary=put(title(14,ice),495,12,280,27)
    private val kicker=title(14,ice)
    private val instruction=title(23).apply { setSingleLine(false); maxLines=2 }
    private val sub=title(17,pale,Typeface.DEFAULT).apply { setSingleLine(false); maxLines=2 }
    private var routing=false
    private val directions=put(context.col(kicker,instruction,sub,gravity=Gravity.CENTER_VERTICAL).apply {
        setPadding((16*unit).roundToInt(),0,(10*unit).roundToInt(),0)
        background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xab102d46.toInt(),0x00102d46)).apply { cornerRadius=16*unit }
        setOnClickListener { if(routing) routeTap() else trip() }
    },479,182,313,151)
    val playerHost=put(FrameLayout(c),12,363,501,111)
    private val idle=put(context.col(title(15,ice).apply { text="MUSIC" },
        title(21).apply { text="Open player" },gravity=Gravity.CENTER_VERTICAL).apply {
        setOnClickListener { openMusic() }
    },30,368,241,92)
    private val actions=put(context.row(
        LaunchKey(c,0,"Maps",maps).weight(1f),
        LaunchKey(c,1,"Phone",phone).weight(1f),
        LaunchKey(c,2,"Apps",apps).weight(1f),
        LaunchKey(c,3,"More",more).weight(1f)
    ),516,364,276,108)
    init {
        setBackgroundColor(Color.BLACK)
        time.setOnClickListener { trip() }
        day.setOnClickListener { trip() }
        conditions.setOnClickListener { trip() }
        temperature.setOnClickListener { trip() }
        velocity.setOnClickListener { carTap() }
    }
    private fun TextView.update(value:CharSequence) {
        if(text.toString()!=value.toString()) text=value
    }
    fun updateClock(clock:CharSequence,date:CharSequence) {
        time.update(clock)
        day.update(date)
    }
    fun vehicle(value:CharSequence,unitName:CharSequence,origin:CharSequence,revs:CharSequence,line:CharSequence) {
        speed.update(value)
        units.update(unitName.toString().trim())
        source.update(origin)
        details.update(if(revs.endsWith(" RPM") && !revs.startsWith("--")) revs else line)
    }
    fun navigation(d:Dashboard,primary:CharSequence,detail:CharSequence) {
        val drive=CompanionLink.drive
        val weather=drive.weather.split("·").map { it.trim() }
        val reading=weather.getOrNull(1).orEmpty()
        val hasWeather=reading.contains("°F")
        temperature.update(if(hasWeather) reading.substringBefore("°F")+"°" else "")
        conditions.update(if(hasWeather) reading.substringAfter("°F").trim() else "")
        summary.update(listOfNotNull(CompanionLink.battery?.let { "Phone $it%" },
            weather.firstOrNull()?.takeIf { hasWeather }).joinToString("   ·   "))
        routing=d.maps || d.banner
        kicker.update(if(routing) "NAVIGATION" else "TRIP")
        instruction.update(if(routing) primary else drive.trip)
        sub.update(if(routing) detail else "")
        directions.visibility=if(routing || drive.trip.isNotEmpty()) VISIBLE else GONE
        playerHost.visibility=if(d.music) VISIBLE else GONE
        idle.visibility=if(d.music) GONE else VISIBLE
        val actionSlot=slots.last()
        val start=if(d.music) 516 else 290
        if(actionSlot.x!=start) {
            actionSlot.x=start
            actionSlot.w=792-start
            requestLayout()
        }
        val clockSize=if(!routing && drive.trip.isBlank()) 86 else 75
        val limit=if(hasWeather) 169 else 280
        val size=minOf(clockSize*unit,time.textSize*limit*unit/time.paint.measureText(time.text.toString()).coerceAtLeast(1f))
        if(kotlin.math.abs(size-time.textSize)>.5f) time.setTextSize(TypedValue.COMPLEX_UNIT_PX,size)
        val y=if(directions.visibility==GONE) 109 else 43
        val ts=slots.first { it.child===time }
        if(ts.y!=y) {
            ts.y=y
            slots.first { it.child===day }.y=y+89
            slots.first { it.child===temperature }.y=y+13
            slots.first { it.child===conditions }.y=y+48
            requestLayout()
        }
    }
    override fun onMeasure(wSpec:Int,hSpec:Int) {
        val w=MeasureSpec.getSize(wSpec)
        val h=MeasureSpec.getSize(hSpec)
        setMeasuredDimension(w,h)
        for(s in slots) if(s.child.visibility!=GONE) s.child.measure(
            MeasureSpec.makeMeasureSpec(s.w*w/800,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(s.h*h/480,MeasureSpec.EXACTLY))
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        for(s in slots) if(s.child.visibility!=GONE) {
            val x=s.x*width/800
            val y=s.y*height/480
            s.child.layout(x,y,x+s.child.measuredWidth,y+s.child.measuredHeight)
        }
    }
}

private class LaunchKey(c:Context,val icon:Int,val caption:String,action:()->Unit):View(c) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER; typeface=MEDIUM }
    private val shape=Path()
    init { contentDescription=caption; isFocusable=true; setOnClickListener { action() } }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onDraw(c:Canvas) {
        c.translate(width*.5f,height*.41f)
        val u=minOf(width/65f,height/94f,resources.displayMetrics.widthPixels/800f)
        c.scale(u,u)
        p.color=if(isPressed || isFocused) 0xff2777b7.toInt() else 0x201d95ed
        c.drawCircle(0f,0f,25f,p)
        p.color=Color.WHITE
        shape.rewind()
        when(icon) {
            0 -> { shape.moveTo(-14f,-1f); shape.lineTo(13f,-13f); shape.lineTo(1f,14f); shape.lineTo(-2f,2f); shape.close(); c.drawPath(shape,p) }
            1 -> { shape.moveTo(-12f,-11f); shape.lineTo(-6f,-12f); shape.lineTo(-3f,-5f); shape.lineTo(-6f,-2f)
                shape.quadTo(-3f,4f,3f,6f); shape.lineTo(6f,3f); shape.lineTo(13f,6f); shape.lineTo(12f,12f)
                shape.cubicTo(3f,16f,-16f,-2f,-12f,-11f); c.drawPath(shape,p) }
            2 -> for(x in -1..1) for(y in -1..1) c.drawCircle(8f*x,8f*y,2.9f,p)
            else -> for(i in -1..1) c.drawCircle(i*9f,0f,2.7f,p)
        }
        p.textSize=14f
        c.drawText(caption,0f,45f,p)
    }
}

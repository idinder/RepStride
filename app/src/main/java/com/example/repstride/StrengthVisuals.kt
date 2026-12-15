package com.example.repstride

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton

/** Presentation-only helpers using the existing day/night palette. */
internal class StrengthVisuals(private val context: Context) {
    fun dp(n:Int)=(n*context.resources.displayMetrics.density+.5f).toInt()
    private fun color(id:Int)=ContextCompat.getColor(context,id)
    private val accent get()=color(R.color.rs_primary)
    private val surface get()=color(R.color.rs_card)
    private val soft get()=ColorUtils.blendARGB(surface,accent,.08f)
    fun column()=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;layoutParams=LinearLayout.LayoutParams(-1,-2)}
    fun text(value:String,size:Float=14f,highlight:Boolean=false,bold:Boolean=false)=TextView(context).apply{
        text=value;textSize=size;setTextColor(if(highlight)accent else color(R.color.rs_text));if(bold)setTypeface(typeface,Typeface.BOLD)
        setPadding(0,dp(3),0,dp(3))
    }
    fun muted(value:String)=text(value,12f).apply{setTextColor(color(R.color.rs_muted))}
    private fun shape(fill:Int,radius:Int=16,border:Boolean=false)=GradientDrawable().apply{setColor(fill);cornerRadius=dp(radius).toFloat();if(border)setStroke(dp(1),color(R.color.rs_outline))}
    fun card(host:LinearLayout,tinted:Boolean=false):LinearLayout=column().apply{
        background=shape(if(tinted)soft else surface,18,true);setPadding(dp(14),dp(12),dp(14),dp(12));layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)};host.addView(this)
    }
    fun heading(host:LinearLayout,value:String){host.addView(text(value,18f,false,true).apply{setPadding(0,dp(4),0,dp(8));if(android.os.Build.VERSION.SDK_INT>=28)isAccessibilityHeading=true})}
    fun button(label:String,action:()->Unit)=MaterialButton(context,null,com.google.android.material.R.attr.materialButtonOutlinedStyle).apply{
        text=label;isAllCaps=false;minHeight=dp(48);cornerRadius=dp(12);setOnClickListener{action()}
    }
    fun toggle(label:String)=button(label){}.apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;iconGravity=MaterialButton.ICON_GRAVITY_END;setIconResource(R.drawable.rs_ic_expand_more)}
    fun expanded(toggle:MaterialButton,label:String,show:Boolean){toggle.text=label;toggle.setIconResource(if(show)R.drawable.rs_ic_expand_less else R.drawable.rs_ic_expand_more);toggle.contentDescription=(if(show)"Collapse " else "Expand ")+label}
    fun reveal(parent:LinearLayout,label:String,body:(LinearLayout)->Unit){
        val toggle=toggle(label);val content=column().apply{visibility=View.GONE};parent.addView(toggle);parent.addView(content);expanded(toggle,label,false)
        toggle.setOnClickListener{val show=content.visibility!=View.VISIBLE;if(show&&content.childCount==0)body(content);content.visibility=if(show)View.VISIBLE else View.GONE;expanded(toggle,label,show)}
    }
    fun tiles(host:LinearLayout,items:List<Pair<String,String>>){
        // Two columns, wrapping labels and values at large font sizes.
        items.chunked(2).forEach { pair ->
            val row=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(6)}}
            pair.forEachIndexed{index,item->val tile=column().apply{background=shape(soft,12);setPadding(dp(10),dp(8),dp(10),dp(8));addView(muted(item.first));addView(text(item.second,22f,true,true))};row.addView(tile,LinearLayout.LayoutParams(0,-1,1f).apply{if(index>0)marginStart=dp(8)})}
            host.addView(row)
        }
    }
    fun divider(host:LinearLayout){host.addView(View(context).apply{setBackgroundColor(color(R.color.rs_outline));importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(-1,dp(1)).apply{topMargin=dp(8);bottomMargin=dp(8)})}
    fun setRow(host:LinearLayout,values:List<String>,header:Boolean=false){
        val row=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(4),dp(4),dp(4));if(header)background=shape(soft,8)}
        values.forEachIndexed{i,v->row.addView((if(header)muted(v)else text(v,14f,i==1,i==1)).apply{gravity=Gravity.CENTER;setPadding(dp(2),dp(4),dp(2),dp(4))},LinearLayout.LayoutParams(0,-2,if(i==0).7f else if(i==2)1.3f else 1f))};host.addView(row)
    }
    fun bar(host:LinearLayout,fraction:Double,secondary:Boolean=false){
        val track=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL;background=shape(color(R.color.rs_outline),6);importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
        val f=fraction.coerceIn(0.0,1.0).toFloat();if(f>0f)track.addView(View(context).apply{background=shape(if(secondary)color(R.color.rs_muted)else accent,6)},LinearLayout.LayoutParams(0,-1,f));if(f<1f)track.addView(View(context),LinearLayout.LayoutParams(0,-1,1f-f));host.addView(track,LinearLayout.LayoutParams(-1,dp(8)).apply{bottomMargin=dp(5)})
    }
    fun bars(host:LinearLayout,points:List<ProgressPoint>,format:(Double)->String){
        if(points.isEmpty()){host.addView(muted("No recorded measurements."));return};val max=points.maxOf{it.value}.takeIf{it>0}?:1.0
        points.forEach{p->host.addView(text("${p.label} · ${format(p.value)}",14f,false,true));if(p.qualifier.isNotBlank())host.addView(muted(p.qualifier));bar(host,p.value/max)}
    }
    /** Zero-based chart; all exact values and qualifiers remain available in accessible native text. */
    fun trend(host:LinearLayout,points:List<ProgressPoint>,format:(Double)->String,columns:Boolean=false){
        if(points.isEmpty()){host.addView(muted("No recorded measurements for this chart."));return}
        tiles(host,listOf("Latest recorded" to format(points.last().value),"Highest shown" to format(points.maxOf{it.value})))
        val ceiling=points.maxOf{it.value}.takeIf{it>0}?:1.0
        val graph=object:View(context){
            private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas:Canvas){super.onDraw(canvas);val left=dp(10).toFloat();val right=(width-dp(10)).toFloat();val top=dp(12).toFloat();val bottom=(height-dp(12)).toFloat();if(right<=left||bottom<=top)return
                paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(1).toFloat();paint.color=color(R.color.rs_outline)
                for(i in 0..4){val y=bottom-(bottom-top)*i/4f;canvas.drawLine(left,y,right,y,paint)}
                fun y(i:Int)=bottom-(points[i].value/ceiling).coerceIn(0.0,1.0).toFloat()*(bottom-top)
                fun x(i:Int)=if(points.size==1)(left+right)/2 else left+(right-left)*i/(points.size-1)
                paint.color=accent
                if(columns){val step=(right-left)/points.size;paint.style=Paint.Style.FILL;for(i in points.indices){val cx=left+step*(i+.5f);canvas.drawRoundRect(cx-step*.32f,y(i),cx+step*.32f,bottom,dp(3).toFloat(),dp(3).toFloat(),paint)}}
                else{val path=Path();points.indices.forEach{if(it==0)path.moveTo(x(it),y(it))else path.lineTo(x(it),y(it))};paint.strokeWidth=dp(2).toFloat();paint.strokeJoin=Paint.Join.ROUND;canvas.drawPath(path,paint);paint.style=Paint.Style.FILL;points.indices.forEach{canvas.drawCircle(x(it),y(it),dp(if(points.size>12)2 else 4).toFloat(),paint)}}
            }
        }.apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
        host.addView(muted("Scale: 0 to ${format(ceiling)}"))
        host.addView(graph,LinearLayout.LayoutParams(-1,dp(146)))
        host.addView(muted("${points.first().label} → ${points.last().label} · ${points.size} observations · equally spaced by observation"))
        reveal(host,"Show chart values"){body->points.forEach{p->body.addView(text("${p.label} · ${format(p.value)}"));if(p.qualifier.isNotBlank())body.addView(muted(p.qualifier))}}
    }
}

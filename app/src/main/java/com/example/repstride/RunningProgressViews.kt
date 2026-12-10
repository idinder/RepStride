package com.example.repstride

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlin.math.abs

/** Native accessible chart rows, no external library. Every plotted value is also readable text. */
class RunningProgressViews(private val context:Context) {
    fun dp(n:Int)=(n*context.resources.displayMetrics.density+.5f).toInt()
    private fun color(id:Int)=ContextCompat.getColor(context,id)
    fun column()=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; layoutParams=LinearLayout.LayoutParams(-1,-2) }
    fun text(value:String, size:Float=14f, accent:Boolean=false, bold:Boolean=false)=TextView(context).apply {
        text=value; textSize=size; setTextColor(color(if(accent) R.color.rs_primary else R.color.rs_text))
        if(bold) setTypeface(typeface,Typeface.BOLD)
        setPadding(0,dp(3),0,dp(3))
    }
    fun muted(value:String)=text(value,12f).apply { setTextColor(color(R.color.rs_muted)) }
    fun heading(host:LinearLayout,value:String) { host.addView(text(value,18f,true,true).apply { setPadding(0,dp(12),0,dp(6)) }) }
    fun card(host:LinearLayout):LinearLayout=column().apply {
        background=GradientDrawable().apply { setColor(color(R.color.rs_card)); cornerRadius=dp(14).toFloat(); setStroke(dp(1),color(R.color.rs_outline)) }
        setPadding(dp(12),dp(8),dp(12),dp(10)); layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(10) }; host.addView(this)
    }
    fun bars(host:LinearLayout,points:List<ProgressPoint>,format:(Double)->String,pace:Boolean=false) {
        if(points.isEmpty()){ host.addView(muted("No recorded measurements for this chart.")); return }
        val scores=points.map { if(pace) 1000.0/it.value else abs(it.value) }
        val max=scores.maxOrNull()?.takeIf{it>0}?:1.0
        if(pace) host.addView(muted("Longer bar = faster pace. Labels show minutes per km."))
        else if(points.any { it.value<0 }) host.addView(muted("Bar length shows magnitude; signed values are printed above each bar."))
        points.forEachIndexed { i,p ->
            val label="${p.label} · ${format(p.value)}${if(p.qualifier.isBlank()) "" else " · ${p.qualifier}"}"
            host.addView(text(label,13f))
            val f=(scores[i]/max).coerceIn(0.0,1.0).toFloat()
            val track=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO; background=GradientDrawable().apply { setColor(color(R.color.rs_outline)); cornerRadius=dp(4).toFloat() } }
            if(f>0) track.addView(View(context).apply { background=GradientDrawable().apply { setColor(color(R.color.rs_primary)); cornerRadius=dp(4).toFloat() } },LinearLayout.LayoutParams(0,-1,f))
            if(f<1) track.addView(View(context),LinearLayout.LayoutParams(0,-1,1-f))
            host.addView(track,LinearLayout.LayoutParams(-1,dp(8)).apply { bottomMargin=dp(5) })
        }
    }
    fun intervalBars(host:LinearLayout,run:RunResult) {
        val rows=run.input.details?.intervals.orEmpty().sortedBy { it.round }.mapNotNull { row -> row.work.resolvedPace?.let { ProgressPoint("Round ${row.round}",it) } }
        if(rows.isNotEmpty()) { heading(host,"Individual work pace"); bars(host,rows,{ProgressMetric.WORK_PACE.format(it)},true) }
    }
}

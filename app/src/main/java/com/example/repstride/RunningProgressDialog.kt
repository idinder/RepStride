package com.example.repstride

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.TimeZone

/** On-demand analytics screen. No writes, no network reads and no new permissions. */
class RunningProgressDialog:DialogFragment() {
    private var job:Job?=null
    private var picker:DatePickerDialog?=null
    private var chooser:androidx.appcompat.app.AlertDialog?=null
    private var from:HistoryDay?=null; private var to:HistoryDay?=null
    private lateinit var owner:String
    private lateinit var ui:RunningProgressViews
    private lateinit var period:Spinner; private lateinit var type:Spinner
    private lateinit var results:LinearLayout; private lateinit var fromButton:MaterialButton; private lateinit var toButton:MaterialButton
    private var selectedGroup:IntervalGroup?=null
    private var activePeriod=RunningPeriod.WEEK; private var activeType:String?=null; private var activeRange:HistoryRange?=null
    private val types=listOf("All running types") + RunningCalculator.supportedRunTypes.filter { it!="Brisk Walking" }
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); setStyle(STYLE_NO_TITLE,0); owner=savedInstanceState?.getString("owner")?:ActiveProfile.key() }
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View {
        ui=RunningProgressViews(requireContext()); val root=ui.column().apply { setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(20)); setBackgroundColor(ContextCompat.getColor(requireContext(),R.color.rs_background)) }
        val scroll=ScrollView(requireContext()).apply { isFillViewport=true; addView(root) }
        val title=LinearLayout(requireContext()).apply { orientation=LinearLayout.HORIZONTAL }
        title.addView(ui.text("Running analytics",23f,true,true),LinearLayout.LayoutParams(0,-2,1f))
        title.addView(button("Close"){dismiss() },LinearLayout.LayoutParams(-2,-2)); root.addView(title)
        root.addView(ui.muted("Local running records only · Brisk Walking excluded. No new sensor data is collected."))
        root.addView(ui.text("Date range")); period=spinner(RunningPeriod.entries.map { it.label }); root.addView(period)
        root.addView(ui.text("Running type")); type=spinner(types); root.addView(type)
        from=state?.getString("from")?.let(RunActivityDates::parse); to=state?.getString("to")?.let(RunActivityDates::parse)
        period.setSelection(state?.getInt("period")?.coerceIn(0,RunningPeriod.entries.lastIndex)?:0)
        type.setSelection(state?.getInt("type")?.coerceIn(0,types.lastIndex)?:0)
        val custom=ui.column(); fromButton=button(""){date(true)};toButton=button(""){date(false)}; custom.addView(fromButton); custom.addView(toButton)
        custom.addView(button("Clear custom dates"){from=null;to=null;dateLabels()});root.addView(custom);dateLabels()
        period.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,id:Long){custom.visibility=if(position==RunningPeriod.CUSTOM.ordinal) View.VISIBLE else View.GONE}
            override fun onNothingSelected(parent:android.widget.AdapterView<*>?)=Unit
        }
        custom.visibility=if(period.selectedItemPosition==RunningPeriod.CUSTOM.ordinal) View.VISIBLE else View.GONE
        root.addView(button("Apply / refresh analytics"){ applyFilters() }); results=ui.column(); root.addView(results)
        return scroll
    }
    override fun onViewCreated(view:View,state:Bundle?) { super.onViewCreated(view,state); applyFilters() }
    override fun onStart(){super.onStart();dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT); if(ActiveProfile.key()!=owner) dismissAllowingStateLoss() }
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("owner",owner);if(::period.isInitialized){out.putInt("period",period.selectedItemPosition);out.putInt("type",type.selectedItemPosition)};out.putString("from",from?.let(ProgressFormat::iso));out.putString("to",to?.let(ProgressFormat::iso))}
    override fun onDestroyView(){job?.cancel();picker?.dismiss();chooser?.dismiss();super.onDestroyView()}
    private fun button(label:String,action:()->Unit)=MaterialButton(requireContext()).apply { text=label; isAllCaps=false; minHeight=ui.dp(48);setOnClickListener{action()} }
    private fun spinner(items:List<String>)=Spinner(requireContext(),Spinner.MODE_DROPDOWN).apply {
        adapter=ArrayAdapter(requireContext(),R.layout.rs_spinner_selected,items).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        background=ContextCompat.getDrawable(requireContext(),R.drawable.rs_dropdown_field);backgroundTintList=null;setPopupBackgroundDrawable(ContextCompat.getDrawable(requireContext(),R.drawable.rs_dropdown_popup))
        setPadding(ui.dp(14),0,ui.dp(44),0);minimumHeight=ui.dp(52);isSaveEnabled=false
    }
    private fun dateLabels(){fromButton.text="From: ${from?.let(ProgressFormat::iso)?:"Any date"}";toButton.text="To: ${to?.let(ProgressFormat::iso)?:"Any date"}"}
    private fun date(start:Boolean){val d=(if(start)from else to)?:HistoryDay.at(System.currentTimeMillis());picker?.dismiss();picker=DatePickerDialog(requireContext(),{_,y,m,day->if(start)from=HistoryDay(y,m+1,day) else to=HistoryDay(y,m+1,day);dateLabels()},d.year,d.month-1,d.day).apply{show()}}
    private fun applyFilters(){
        job?.cancel();results.removeAllViews();selectedGroup=null
        activePeriod=RunningPeriod.entries[period.selectedItemPosition.coerceAtLeast(0)];activeType=types.getOrNull(type.selectedItemPosition)?.takeUnless{it==types.first()}
        val now=System.currentTimeMillis(); val zone=TimeZone.getDefault()
        activeRange=try { activePeriod.range(now,zone,from,to) } catch(e:IllegalArgumentException){results.addView(ui.text(e.message?:"Invalid date range"));return}
        load(now,zone)
    }
    private fun load(now:Long=System.currentTimeMillis(),zone:TimeZone=TimeZone.getDefault()){
        val range=activeRange?:return; val runType=activeType; val group=selectedGroup
        job?.cancel();results.removeAllViews();results.addView(ui.muted("Calculating local analytics…"))
        job=viewLifecycleOwner.lifecycleScope.launch {
            try {
                val data=StorageManager(requireContext(),owner).runningProgress(range,now,zone,runType,group)
                if(ActiveProfile.key()!=owner){dismissAllowingStateLoss();return@launch}
                results.removeAllViews(); render(data,range,now,zone)
            } catch(e:CancellationException){throw e} catch(e:Exception){results.removeAllViews();results.addView(ui.text("Analytics unavailable: ${e.message?:"Could not read history."}"))}
        }
    }
    private fun render(s:RunningProgressSnapshot,range:HistoryRange,now:Long,zone:TimeZone){
        val v=s.volume; results.addView(ui.muted("Applied: ${activePeriod.label} · ${activeType?:"All running types"}"))
        if(v.sessions==0){results.addView(ui.text("No running sessions in this range.",16f));return}
        val overview=ui.card(results); ui.heading(overview,"Overview")
        fun line(label:String,value:String){overview.addView(ui.text("$label: $value",15f))}
        line("Running sessions",v.sessions.toString());line("Total distance",ProgressMetric.DISTANCE.format(v.distanceMetres/1000.0));line("Total duration",ProgressFormat.duration(v.durationSeconds))
        line("Weighted average pace",v.weightedPaceSeconds?.let(ProgressMetric.PACE::format)?:"Unavailable");line("Weighted average HR",v.weightedAverageHr?.let(ProgressMetric.HR::format)?:"Unavailable")
        if(v.hrRecordedSeconds>0) overview.addView(ui.muted("HR covers ${ProgressFormat.duration(v.hrRecordedSeconds)} of recorded running time."))
        line("Session training load",v.trainingLoad?.let(ProgressMetric.LOAD::format)?:"Unavailable");overview.addView(ui.muted("RPE recorded for ${v.rpeRecordedSessions}/${v.sessions} sessions; missing load is not zero."))
        line("Longest run",s.longestKm?.let(ProgressMetric.DISTANCE::format)?.plus(" · ${s.longestDate}")?:"Unavailable");line("Current-week mileage within selection",ProgressMetric.DISTANCE.format(s.currentWeekKm))
        val volume=ui.card(results);ui.heading(volume,"Running volume")
        val kinds=listOf("Weekly distance","Monthly distance","Weekly duration","Weekly frequency","Weekly training load","Running-type distribution")
        val graph=spinner(kinds);volume.addView(graph);val plots=ui.column();volume.addView(plots)
        fun drawVolume(index:Int){plots.removeAllViews();if(index==5){ui.bars(plots,s.typeCounts.map { ProgressPoint(it.key,it.value.toDouble()) },{ "${it.toInt()} sessions" });return}
            val monthly=index==1;val buckets=ProgressBuckets.recent(if(monthly)s.months else s.weeks,range,now,zone,monthly)
            plots.addView(ui.muted("Most recent ${buckets.size} ${if(monthly)"calendar months" else "Monday-start weeks"} in the applied range. Boundary buckets may be partial."))
            val points=buckets.mapNotNull{b->when(index){0,1->ProgressPoint(b.label,b.metres/1000.0);2->ProgressPoint(b.label,b.seconds.toDouble());3->ProgressPoint(b.label,b.sessions.toDouble());else->if(b.sessions==0) ProgressPoint(b.label,0.0,"No runs") else b.load?.let{ProgressPoint(b.label,it,"${b.loadCount}/${b.sessions} RPE recorded")} }}
            if(index==4&&points.size<buckets.size) plots.addView(ui.muted("Periods with running but no RPE are omitted, not treated as zero."))
            val fmt:(Double)->String=when(index){0,1->ProgressMetric.DISTANCE::format;2->ProgressMetric.DURATION::format;3->{x->"${x.toInt()} sessions"};else->ProgressMetric.LOAD::format};ui.bars(plots,points,fmt)
        }
        graph.onItemSelectedListener=listener(::drawVolume);drawVolume(0)
        val trends=ui.card(results);ui.heading(trends,"Session progression")
        val metrics=when(activeType){"Easy run"->listOf(ProgressMetric.PACE,ProgressMetric.HR,ProgressMetric.DISTANCE,ProgressMetric.RPE,ProgressMetric.DURATION,ProgressMetric.LOAD);"Long run"->listOf(ProgressMetric.LONGEST,ProgressMetric.DISTANCE,ProgressMetric.DURATION,ProgressMetric.HR,ProgressMetric.PACE,ProgressMetric.RPE,ProgressMetric.LOAD);"Interval run"->listOf(ProgressMetric.PACE,ProgressMetric.HR,ProgressMetric.DISTANCE,ProgressMetric.DURATION,ProgressMetric.RPE,ProgressMetric.LOAD);"Tempo run"->ProgressMetric.entries.filter{!it.interval&&it!=ProgressMetric.LONGEST};else->ProgressMetric.entries.filter{!it.interval&&!it.tempo}}
        trendChart(trends,metrics,s)
        if(activeType==null||activeType=="Easy run"){
            val easy=ui.card(results);ui.heading(easy,"Easy run · comparable heart rates");easy.addView(ui.muted("5 bpm bands of session-average HR. Compare recorded pace at similar heart rates; terrain, weather and recovery still matter."))
            if(s.hrBands.none{it.count>=2}) easy.addView(ui.muted("At least two easy runs in the same HR band are needed."))
            s.hrBands.filter{it.count>=2}.forEach{b->easy.addView(ui.text("${b.lower}–${b.lower+4} bpm · ${b.count} runs",15f,true,true));easy.addView(ui.text("${b.earliest.label}: ${ProgressMetric.PACE.format(b.earliest.value)} (${b.earliest.qualifier})\n${b.latest.label}: ${ProgressMetric.PACE.format(b.latest.value)} (${b.latest.qualifier})\nWeighted pace: ${ProgressMetric.PACE.format(b.weightedPace)}"))}
        }
        if(activeType==null||activeType=="Interval run"){
            val interval=ui.card(results);ui.heading(interval,"Equivalent interval workouts")
            if(s.group==null){interval.addView(ui.muted("No intervals with a complete comparable configuration (work, recovery, planned rounds, recovery type and final recovery). Individual reports remain available."))}
            else {
                interval.addView(ui.text(s.group.label,14f,true,true));interval.addView(ui.muted("${s.matchedGroupSessions} equivalent sessions in range. General overview above includes all selected running records."))
                interval.addView(button("Choose interval configuration"){
                    chooser?.dismiss();chooser=MaterialAlertDialogBuilder(requireContext()).setTitle("Equivalent configurations").setItems(s.groups.map{it.label}.toTypedArray()){_,i->selectedGroup=s.groups[i];load(now,zone)}.setNegativeButton("Cancel",null).show()
                });if(s.clippedGroups)interval.addView(ui.muted("Showing the 50 most recently used configurations in this range."))
                trendChart(interval,ProgressMetric.entries.filter{it.interval},s)
                ui.heading(interval,"Latest equivalent comparison");s.comparedDates?.let{interval.addView(ui.muted(it))};interval.addView(ui.text(s.comparison?:"At least two equivalent sessions are needed."))
            }
        }
        if(activeType==null){val tempo=ui.card(results);ui.heading(tempo,"Tempo phase progression");trendChart(tempo,ProgressMetric.entries.filter{it.tempo},s)}
        results.addView(ui.muted("Statistics describe recorded performance, not a clinical fitness assessment. Charts omit unavailable measurements and label estimated or partial interval data."))
    }
    private fun trendChart(host:LinearLayout,metrics:List<ProgressMetric>,s:RunningProgressSnapshot){
        val picker=spinner(metrics.map{it.label});host.addView(picker);val chart=ui.column();host.addView(chart)
        fun draw(index:Int){val m=metrics[index];chart.removeAllViews();chart.addView(ui.muted("Most recent 24 available observations (oldest → newest). Missing values omitted."));ui.bars(chart,s.series[m].orEmpty().takeLast(24),m::format,m.pace)}
        picker.onItemSelectedListener=listener(::draw);draw(0)
    }
    private fun listener(draw:(Int)->Unit)=object:android.widget.AdapterView.OnItemSelectedListener{override fun onItemSelected(parent:android.widget.AdapterView<*>?,view:View?,position:Int,id:Long)=draw(position);override fun onNothingSelected(parent:android.widget.AdapterView<*>?)=Unit}
    companion object { fun open(manager:androidx.fragment.app.FragmentManager){if(!manager.isStateSaved&&manager.findFragmentByTag("running_progress")==null) RunningProgressDialog().show(manager,"running_progress")} }
}

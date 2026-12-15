package com.example.repstride

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone

/** Reads local history only; no changes to sessions, drafts, or cloud data. */
class StrengthProgressDialog:DialogFragment() {
    private lateinit var owner:String
    private lateinit var ui:StrengthVisuals
    private lateinit var results:LinearLayout
    private lateinit var rangeButton:MaterialButton
    private lateinit var custom:LinearLayout
    private lateinit var fromButton:MaterialButton
    private lateinit var toButton:MaterialButton
    private var period=RunningPeriod.WEEK
    private var start:HistoryDay?=null;private var end:HistoryDay?=null
    private var key:StrengthExerciseKey?=null;private var load:Int?=null
    private var metric=StrengthMetric.BEST
    private var job:Job?=null;private var picker:DatePickerDialog?=null;private var chooser:androidx.appcompat.app.AlertDialog?=null
    override fun onCreate(state:Bundle?) { super.onCreate(state);setStyle(STYLE_NO_TITLE,0);owner=state?.getString("owner")?:ActiveProfile.key()
        period=RunningPeriod.entries.firstOrNull{it.name==state?.getString("period")}?:RunningPeriod.WEEK
        start=state?.getString("start")?.let(RunActivityDates::parse);end=state?.getString("end")?.let(RunActivityDates::parse)
        key=state?.getString("exercise")?.let{StrengthExerciseKey(it,state.getString("variation").orEmpty())}
        load=state?.takeIf{it.containsKey("load")}?.getInt("load")
        metric=StrengthMetric.entries.firstOrNull{it.name==state?.getString("metric")}?:StrengthMetric.BEST
    }
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View {
        ui=StrengthVisuals(requireContext())
        val root=ui.column().apply{setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(20));setBackgroundColor(ContextCompat.getColor(requireContext(),R.color.rs_background))}
        val title=LinearLayout(requireContext()).apply{orientation=LinearLayout.HORIZONTAL}
        title.addView(ui.text("Strength analytics",23f,true,true),LinearLayout.LayoutParams(0,-2,1f));title.addView(button("Close"){dismiss()},LinearLayout.LayoutParams(-2,-2));root.addView(title)
        root.addView(ui.muted("TRAINING INSIGHTS · Saved strength sessions"))
        root.addView(ui.muted("Recorded measurements only. No estimated effective bodyweight or fitness scores."))
        rangeButton=button(period.label){choose("Date range",RunningPeriod.entries.map{it.label}){period=RunningPeriod.entries[it];dateLabels();if(period!=RunningPeriod.CUSTOM)refresh()}};root.addView(rangeButton)
        custom=ui.column();fromButton=button(""){date(true)};toButton=button(""){date(false)};custom.addView(fromButton);custom.addView(toButton);custom.addView(button("Clear custom dates"){start=null;end=null;dateLabels()});root.addView(custom)
        root.addView(button("Apply / refresh analytics"){refresh()});results=ui.column();root.addView(results);dateLabels()
        return ScrollView(requireContext()).apply{isFillViewport=true;addView(root)}
    }
    override fun onViewCreated(view:View,state:Bundle?){super.onViewCreated(view,state);refresh()}
    override fun onStart(){super.onStart();dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);if(ActiveProfile.key()!=owner)dismissAllowingStateLoss()}
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("owner",owner);out.putString("period",period.name);out.putString("start",start?.let(ProgressFormat::iso));out.putString("end",end?.let(ProgressFormat::iso));out.putString("exercise",key?.name);out.putString("variation",key?.variation);load?.let{out.putInt("load",it)};out.putString("metric",metric.name)}
    override fun onDestroyView(){job?.cancel();picker?.dismiss();chooser?.dismiss();super.onDestroyView()}
    private fun button(label:String,action:()->Unit)=ui.button(label,action)
    private fun choose(title:String,items:List<String>,action:(Int)->Unit){if(items.isEmpty())return;chooser?.dismiss();chooser=MaterialAlertDialogBuilder(requireContext()).setTitle(title).setItems(items.toTypedArray()){_,which->action(which)}.setNegativeButton("Cancel",null).show()}
    private fun dateLabels(){rangeButton.text=period.label;custom.visibility=if(period==RunningPeriod.CUSTOM)View.VISIBLE else View.GONE;fromButton.text="From: ${start?.let(ProgressFormat::iso)?:"Any date"}";toButton.text="To: ${end?.let(ProgressFormat::iso)?:"Any date"}"}
    private fun date(first:Boolean){val d=(if(first)start else end)?:HistoryDay.at(System.currentTimeMillis());picker?.dismiss();picker=DatePickerDialog(requireContext(),{_,y,m,day->if(first)start=HistoryDay(y,m+1,day)else end=HistoryDay(y,m+1,day);dateLabels()},d.year,d.month-1,d.day).apply{show()}}
    private fun refresh(){job?.cancel();results.removeAllViews();if(ActiveProfile.key()!=owner){dismissAllowingStateLoss();return}
        val now=System.currentTimeMillis();val zone=TimeZone.getDefault();val range=try{period.range(now,zone,start,end)}catch(e:IllegalArgumentException){results.addView(ui.text(e.message?:"Invalid date range"));return}
        results.addView(ui.muted("Calculating local analytics…"));val wantedKey=key;val wantedLoad=load
        job=viewLifecycleOwner.lifecycleScope.launch {try{
            val storage=StorageManager(requireContext(),owner)
            var data=storage.strengthProgress(range,zone,wantedKey,wantedLoad)
            if(data.sessions>0 && data.selectedSessions==0L)data=storage.strengthProgress(range,zone,null,null)
            else if(data.selectedSessions>0 && data.load !in data.loads)data=storage.strengthProgress(range,zone,data.key,null)
            if(ActiveProfile.key()!=owner){dismissAllowingStateLoss();return@launch}
            key=data.key;load=data.load;results.removeAllViews();render(data)
        }catch(e:CancellationException){throw e}catch(e:Exception){results.removeAllViews();results.addView(ui.text("Analytics unavailable: ${e.message?:"Could not read history."}"))}}
    }
    private fun loadText(v:Int?)=when{v==null->"Unavailable";v<0->"Added load not recorded";else->"${AddedLoad.text(v)} kg added"}
    private fun render(s:StrengthProgressSnapshot){
        results.addView(ui.muted("Applied: ${period.label}. Totals cover all matching sessions; graphs show up to 24 recent recorded observations or weeks."))
        if(s.sessions==0L){results.addView(ui.text("No strength sessions in this range."));return}
        val overview=ui.card(results,true);ui.heading(overview,"Training overview")
        ui.tiles(overview,listOf("Sessions" to s.sessions.toString(),"Working sets" to s.sets.toString(),"Repetitions" to s.reps.toString(),"Hold time" to ProgressFormat.duration(s.holdSeconds)))
        overview.addView(ui.muted("Split squat repetitions include both legs; each logged set counts once. Holds are separate from reps."))
        val e=ui.card(results);ui.heading(e,"Exercise progression")
        e.addView(button(s.key?.label?:"Select exercise"){choose("Exercise / variation",s.exerciseKeys.map{it.label}){key=s.exerciseKeys[it];load=null;refresh()}})
        if(s.clippedKeys)e.addView(ui.muted("Showing up to 100 recent exercise variations; narrow the date range for older variations."))
        e.addView(button(loadText(s.load)){choose("Recorded added load",s.loads.map{loadText(it)}){load=s.loads[it];refresh()}})
        if(s.clippedLoads)e.addView(ui.muted("Showing up to 100 recent added loads; narrow the date range for older loads."))
        val unit=when{ExerciseUnits.timed(s.key?.name.orEmpty())->"sec";ExerciseCatalog.perLeg(s.key?.name.orEmpty())->"reps/leg";else->"reps"}
        e.addView(ui.muted("${s.selectedSessions} sessions · ${s.selectedSets} sets (all loads)"));ui.tiles(e,listOf("Best matching set" to (s.bestQuantity?.let{"$it $unit"}?:"—"),"Heaviest added load" to (s.maxLoad?.let{loadText(it)}?:"—")))
        e.addView(ui.muted(if(s.load==-1)"Unknown loads are shown separately; do not infer comparable resistance." else "Quantity charts use only sets at the selected added load. Bodyweight, technique, effort and set counts can differ."))
        val metrics=listOf(StrengthMetric.BEST,StrengthMetric.TOTAL,StrengthMetric.SETS,StrengthMetric.MAX_LOAD,StrengthMetric.RIR).filter{it!=StrengthMetric.RIR||unit!="sec"}
        if(metric !in metrics)metric=metrics.first()
        val graphButton=button(metric.label){};e.addView(graphButton);val graph=ui.column();e.addView(graph)
        fun plot(){graph.removeAllViews();graphButton.text=metric.label;ui.trend(graph,s.series[metric].orEmpty(),{v->when(metric){StrengthMetric.BEST,StrengthMetric.TOTAL->"${v.toInt()} $unit";StrengthMetric.SETS->"${v.toInt()} sets";StrengthMetric.MAX_LOAD->String.format(Locale.US,"%.2f kg",v);else->String.format(Locale.US,"%.1f RIR (capped)",v)}})}
        graphButton.setOnClickListener{choose("Progression metric",metrics.map{it.label}){metric=metrics[it];plot()}};plot()
        if(unit!="sec") {ui.heading(e,"Recorded effort distribution");e.addView(ui.muted("RIR recorded for ${s.selectedRirCount}/${s.selectedSets} sets at all loads. 5+ is a lower bound."));ui.bars(e,s.rirCounts.mapIndexed{i,n->ProgressPoint(if(i==5)"5+ RIR" else "$i RIR",n.toDouble())},{"${it.toLong()} sets"})}
        val vol=ui.card(results);ui.heading(vol,"Weekly training volume");vol.addView(ui.muted("Weeks with recorded sessions in the selected range; edge weeks may be partial."));ui.trend(vol,s.weeks.map{ProgressPoint(it.label,it.sets.toDouble(),"${it.sessions} sessions")},{"${it.toLong()} sets"},true)
        val muscles=ui.card(results);ui.heading(muscles,"Muscle-group volume · ${period.label}");muscles.addView(ui.muted("Approximate catalog mapping. Direct and indirect sets are separate, not additive. One set can involve multiple muscles. Variation-specific technique is not inferred."))
        val muscleMax=MuscleGroup.entries.maxOf{m->maxOf(s.muscles[m]?.direct?:0L,s.muscles[m]?.indirect?:0L)}.coerceAtLeast(1L).toDouble()
        MuscleGroup.entries.forEach{m->val direct=s.muscles[m]?.direct?:0L;val indirect=s.muscles[m]?.indirect?:0L;muscles.addView(ui.text(m.label,15f,false,true));muscles.addView(ui.muted("$direct direct sets"));ui.bar(muscles,direct/muscleMax);muscles.addView(ui.muted("$indirect indirect sets"));ui.bar(muscles,indirect/muscleMax,true)}
        if(s.unmappedSets>0)muscles.addView(ui.muted("${s.unmappedSets} sets from unclassified exercises not allocated to muscle groups."))
        val body=ui.card(results);ui.heading(body,"Bodyweight at workout");body.addView(ui.text(s.latestBodyweight?.let{"Latest recorded: ${AddedLoad.text(it)} kg"}?:"No recorded bodyweight"));ui.trend(body,s.series[StrengthMetric.BODYWEIGHT].orEmpty(),{String.format(Locale.US,"%.2f kg",it)});body.addView(ui.muted("Only bodyweight entered on saved sessions is used; no effective load or tonnage estimate."))
        val session=ui.card(results);ui.heading(session,"Session effort and duration");ui.heading(session,"Session RPE");ui.trend(session,s.series[StrengthMetric.SESSION_RPE].orEmpty(),{"${it.toInt()}/10 RPE"});ui.divider(session);ui.heading(session,"Recorded duration");ui.trend(session,s.series[StrengthMetric.SESSION_DURATION].orEmpty(),{ProgressFormat.duration(it.toLong())})
    }
    companion object{fun open(manager:androidx.fragment.app.FragmentManager){if(!manager.isStateSaved&&manager.findFragmentByTag("strength_progress")==null)StrengthProgressDialog().show(manager,"strength_progress")}}
}

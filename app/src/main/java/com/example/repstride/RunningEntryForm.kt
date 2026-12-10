package com.example.repstride

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Dynamic optional sections; persisted in the fragment's draft bundle, not in Room. */
class RunningEntryForm(private val host: LinearLayout, private val values: MutableMap<String, String>,
                       private val changed: () -> Unit,
                       private val choosePreset: () -> Unit, private val savePreset: () -> Unit,
                       private val deletePreset: () -> Unit, private val previous: () -> Unit) {
    private val context = host.context
    private var type = ""
    private var detailed = false
    private var roundsHost: LinearLayout? = null
    private var timeline: TextView? = null
    private var timelineBar: LinearLayout? = null
    private var countRendered = -1
    private var finalRendered = ""
    private var expandedRounds = mutableSetOf<Int>()
    private var building = false
    private var configurationOpen = false
    private fun dp(n: Int) = (n * context.resources.displayMetrics.density + .5f).toInt()
    private fun color(id: Int) = ContextCompat.getColor(context, id)
    private fun get(k: String) = values[k].orEmpty()
    private fun set(k: String, v: String) { values[k] = v }
    private fun box() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(-1, -2) }
    private fun add(parent: LinearLayout, v: View, top: Int = 6) {
        parent.addView(v, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(top) })
    }
    private fun label(parent: LinearLayout, title: String, strong: Boolean = false): TextView = TextView(context).apply {
        text = title; textSize = if (strong) 16f else 13f
        setTextColor(color(if (strong) R.color.rs_primary else R.color.rs_muted)); if (strong) setTypeface(typeface, Typeface.BOLD)
        add(parent, this)
    }
    private fun card(parent: LinearLayout): LinearLayout {
        val body = box().apply { setPadding(dp(12),dp(8),dp(12),dp(12)) }
        val card = MaterialCardView(context).apply { radius = dp(14).toFloat(); cardElevation = 0f; strokeWidth = dp(1); setStrokeColor(color(R.color.rs_outline)); setCardBackgroundColor(color(R.color.rs_card)); addView(body, ViewGroup.LayoutParams(-1,-2)) }
        add(parent, card, 10); return body
    }
    private fun button(parent: LinearLayout, title: String, action: () -> Unit): MaterialButton = MaterialButton(context).apply {
        text = title; minHeight = dp(48); isAllCaps = false
        backgroundTintList = ColorStateList.valueOf(color(R.color.rs_card)); strokeColor = ColorStateList.valueOf(color(R.color.rs_control_outline)); strokeWidth = dp(1); setTextColor(color(R.color.rs_primary))
        setOnClickListener { action() }; add(parent, this)
    }
    private fun field(parent: LinearLayout, key: String, hint: String, textInput: Boolean = false, max: Int = 8, helper: String? = null, localChange: (() -> Unit)? = null): TextInputEditText {
        val layout = TextInputLayout(context).apply { this.hint = hint; boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE; helperText = helper }
        val edit = TextInputEditText(layout.context).apply {
            inputType = if (textInput) InputType.TYPE_CLASS_TEXT else InputType.TYPE_CLASS_NUMBER
            setSingleLine(true); filters = arrayOf(InputFilter.LengthFilter(max)); setText(get(key))
        }
        layout.addView(edit, LinearLayout.LayoutParams(-1,-2)); add(parent, layout)
        edit.addTextChangedListener(object: TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                set(key,s.toString()); localChange?.invoke(); if (!building) { changed(); if (key in setOf("completed","planned","work","recovery","warmup","cooldown")) refreshRoundsAndTimeline() }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        }); return edit
    }
    private fun choice(parent: LinearLayout, key: String, title: String, items: List<Pair<String,String>>) {
        label(parent,title)
        val spinner = Spinner(context, Spinner.MODE_DROPDOWN).apply {
            contentDescription = title; minimumHeight = dp(48); setBackgroundResource(R.drawable.rs_dropdown_field); setPopupBackgroundResource(R.drawable.rs_dropdown_popup); setPadding(dp(12),0,dp(36),0)
            adapter = ArrayAdapter(context,R.layout.rs_spinner_selected,items.map { it.second }).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }
        val index = items.indexOfFirst { it.first == get(key) }.coerceAtLeast(0)
        set(key,items[index].first); spinner.setSelection(index,false); add(parent,spinner)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!spinner.isAttachedToWindow) return
                val next = items[pos].first
                if (get(key) != next) { set(key,next); if (!building) { changed(); refreshRoundsAndTimeline() } }
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
    }
    fun render(type: String, detailed: Boolean) {
        this.type = type; this.detailed = detailed; building = true
        host.removeAllViews(); roundsHost = null; timeline = null; timelineBar = null; countRendered = -1; finalRendered = ""
        when (type) {
            "Interval run" -> interval()
            "Tempo run" -> if (detailed) tempo() else label(host,"Detailed Log adds tempo-phase measurements.")
        }
        building = false; refreshRoundsAndTimeline()
    }
    private fun interval() {
        val panel = card(host); label(panel,"Interval configuration",true)
        label(panel,"Planned quantities are separate from measured rounds.")
        button(panel,"Choose interval preset",choosePreset)
        button(panel,"Use previous configuration",previous)
        field(panel,"name","Workout name (optional)",true,100)
        choice(panel,"workUnit","Work measurement", listOf("TIME" to "Time (seconds)","DISTANCE" to "Distance (metres)"))
        field(panel,"work","Planned work (sec or m)")
        choice(panel,"recoveryUnit","Recovery measurement", listOf("TIME" to "Time (seconds)","DISTANCE" to "Distance (metres)"))
        field(panel,"recovery","Planned recovery (sec or m)")
        field(panel,"planned","Planned rounds (1–60)")
        field(panel,"completed","Completed rounds (0–60)")
        val extras=box()
        button(panel,"Warm-up, cool-down & recovery details ${if(configurationOpen) "▴" else "▾"}") { configurationOpen=!configurationOpen; extras.visibility=if(configurationOpen) View.VISIBLE else View.GONE; (panel.getChildAt(panel.indexOfChild(extras)-1) as MaterialButton).text="Warm-up, cool-down & recovery details ${if(configurationOpen) "▴" else "▾"}" }
        add(panel,extras); extras.visibility=if(configurationOpen) View.VISIBLE else View.GONE
        field(extras,"warmup","Warm-up seconds (optional)")
        field(extras,"cooldown","Cool-down seconds (optional)")
        choice(extras,"recoveryType","Recovery type",listOf("" to "Not recorded") + RecoveryType.entries.map { it.name to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } })
        choice(extras,"finalRecovery","Recovery after final completed work interval?",listOf("" to "Not recorded","yes" to "Yes","no" to "No"))
        timeline = label(panel,""); timelineBar = box().apply { orientation = LinearLayout.HORIZONTAL }; add(panel,timelineBar!!)
        val management=box()
        button(panel,"Manage custom presets ▾") { management.visibility=if(management.visibility==View.VISIBLE) View.GONE else View.VISIBLE }
        add(panel,management); management.visibility=View.GONE
        button(management,"Save / update custom preset",savePreset)
        button(management,"Delete custom preset",deletePreset)
        if (detailed) { label(host,"Individual completed intervals",true); label(host,"Enter measured values only. Use planned values only if they match what you actually did. Only completed rounds and applicable recovery phases are saved."); roundsHost = box().also { add(host,it) } }
        else if (values.keys.any { it.startsWith("round.") && get(it).isNotBlank() }) label(host,"Previously entered detailed round data will be retained when saving.")
    }
    private fun refreshRoundsAndTimeline() {
        if (type != "Interval run") return
        val count = get("completed").toIntOrNull()?.takeIf { it in 0..60 } ?: 0
        val planned = get("planned").toIntOrNull()?.takeIf { it in 1..60 }
        val work = get("work").toIntOrNull()?.takeIf { it > 0 }
        val recovery = get("recovery").toIntOrNull()?.takeIf { it > 0 }
        fun unit(k: String) = if (get(k+"Unit")=="DISTANCE") "m" else "s"
        timeline?.text = if (planned == null || work == null || recovery == null) "Enter planned quantities and rounds to preview." else
            "Planned: $planned × $work ${unit("work")} / $recovery ${unit("recovery")} recovery\nActual completed: $count/$planned\nTimeline: warm-up • work / recovery • cool-down (schematic; not time-scaled)."
        timelineBar?.let { bar ->
            bar.removeAllViews()
            fun segment(colorId: Int, weight: Float, alpha: Float = 1f) { bar.addView(View(context).apply { setBackgroundColor(color(colorId)); this.alpha=alpha }, LinearLayout.LayoutParams(0,dp(10),weight).apply { marginEnd=dp(1) }) }
            if (planned != null && work != null && recovery != null) {
                segment(R.color.rs_muted,1f,.6f)
                repeat(maxOf(planned,count)) { i -> segment(R.color.rs_primary,1f,if (i<count) 1f else .25f); if (i != count-1 || get("finalRecovery") != "no") segment(R.color.rs_muted,.8f,.55f) }
                segment(R.color.rs_muted,1f,.6f)
            }
        }
        if (!detailed || (count == countRendered && finalRendered == get("finalRecovery"))) return
        countRendered = count; finalRendered = get("finalRecovery")
        val list = roundsHost ?: return; list.removeAllViews()
        if (count == 0) label(list,"No completed rounds to enter.")
        for (i in 1..count) {
            val p = card(list); val body = box()
            val isOpen = i in expandedRounds
            val head = button(p,"Round $i ${if (isOpen) "▴" else "▾"}") {
                if (i in expandedRounds) expandedRounds.remove(i) else expandedRounds.add(i)
                if (i in expandedRounds && body.childCount==0) roundFields(body,i,count)
                body.visibility = if (i in expandedRounds) View.VISIBLE else View.GONE
                (p.getChildAt(0) as MaterialButton).text = "Round $i ${if (i in expandedRounds) "▴" else "▾"}"
            }
            head.contentDescription = "Expand or collapse interval $i"
            add(p,body); body.visibility = if (isOpen) View.VISIBLE else View.GONE
            if (isOpen) roundFields(body,i,count)
        }
    }
    private fun roundFields(body: LinearLayout,i: Int,count: Int) {
        val prefix="round.$i."
    // Construct measurement fields only on expansion.
        label(body,"Work phase",true)
        var preview: TextView? = null
        fun update() {
            preview?.text = runCatching {
                val o=RunningEntryInput.observation(get(prefix+"w.sec"),get(prefix+"w.m"),get(prefix+"w.pace"),get(prefix+"w.hr"),get(prefix+"w.max"),"Round $i work")
                observationText(o)
            }.getOrElse { it.message ?: "Check work measurements." }
        }
        val sec = field(body,prefix+"w.sec","Actual work seconds",localChange=::update)
        val m = field(body,prefix+"w.m","Actual work metres",localChange=::update)
        button(body,"Use planned work quantity as actual") {
            val quantity = get("work"); if (quantity.isNotBlank()) (if (get("workUnit")=="DISTANCE") m else sec).setText(quantity)
        }
        field(body,prefix+"w.pace","Work pace (MM:SS/km)",true,9,localChange=::update)
        field(body,prefix+"w.hr","Work average HR (bpm)",localChange=::update)
        field(body,prefix+"w.max","Work maximum HR (bpm)",localChange=::update)
        preview=label(body,""); update()
        if (i < count || get("finalRecovery") != "no") {
            label(body,"Recovery phase",true)
            val recSec=field(body,prefix+"r.sec","Actual recovery seconds")
            val recM=field(body,prefix+"r.m","Actual recovery metres")
            button(body,"Use planned recovery quantity as actual") {
                val quantity=get("recovery"); if (quantity.isNotBlank()) (if (get("recoveryUnit")=="DISTANCE") recM else recSec).setText(quantity)
            }
            field(body,prefix+"r.hr","Recovery average HR (bpm)")
        }
        field(body,prefix+"rpe","Interval RPE (1–10)")
    }
    private fun observationText(o: PhaseObservation): String {
        val parts=listOfNotNull(o.resolvedPace?.let { "Pace ${RunningCalculator.paceText(it)}/km" },
            o.resolvedMetres?.takeIf { o.metres==null }?.let { "Derived distance ${ActivityRecord.decimal(it)} m" },
            o.resolvedSeconds?.takeIf { o.seconds==null }?.let { "Derived duration ${ActivityRecord.decimal(it)} s" })
        return parts.joinToString(" • ").ifBlank { "Add time, distance or pace to calculate missing values." }
    }
    private fun tempo() {
        val panel=card(host); label(panel,"Tempo phase (optional)",true); label(panel,"Overall session pace is separate from tempo pace.")
        field(panel,"tempo.warm","Warm-up seconds")
        var preview: TextView?=null
        fun update() { preview?.text=runCatching { observationText(RunningEntryInput.observation(get("tempo.sec"),get("tempo.m"),get("tempo.pace"),get("tempo.hr"),"","Tempo")) }.getOrElse { it.message ?: "Check tempo measurements." } }
        field(panel,"tempo.sec","Actual tempo seconds",localChange=::update)
        field(panel,"tempo.m","Actual tempo metres",localChange=::update)
        field(panel,"tempo.pace","Tempo pace (MM:SS/km)",true,9,localChange=::update)
        field(panel,"tempo.hr","Average tempo HR (bpm)",localChange=::update)
        preview=label(panel,""); update()
        field(panel,"tempo.cool","Cool-down seconds")
    }
    fun configuration() = RunningEntryInput.config(values)
    fun applyTemplate(config: IntervalConfiguration) {
        // Invoked only after confirmation; performance is never copied from a template.
        values.keys.filter { it.startsWith("round.") }.toList().forEach { values.remove(it) }
        expandedRounds.clear()
        set("name",config.name.orEmpty()); set("work",config.work.value.toString()); set("workUnit",config.work.unit.name)
        set("recovery",config.recovery.value.toString()); set("recoveryUnit",config.recovery.unit.name)
        set("planned",config.plannedRounds.toString()); set("completed","")
        set("warmup",config.warmupSeconds?.toString().orEmpty()); set("cooldown",config.cooldownSeconds?.toString().orEmpty())
        set("recoveryType",config.recoveryType?.name.orEmpty()); set("finalRecovery","")
        render(type,detailed); changed()
    }
    fun clearConfiguration() { values.keys.filter { !it.startsWith("tempo.") }.toList().forEach { values.remove(it) }; expandedRounds.clear(); render(type,detailed); changed() }
    fun hasRoundData() = values.any { (k,v) -> k.startsWith("round.") && v.isNotBlank() }
    fun details(date: String, notes: String) = RunningEntryInput.details(type, values, date, notes)
}

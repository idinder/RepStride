package com.example.repstride

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import androidx.appcompat.app.AlertDialog
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Profile-local preferences. These never touch Room or the history sync protocol. */
internal class ExerciseFavourites(context: Context, private val owner: String) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_exercise_picker_v1", Context.MODE_PRIVATE)
    private val key = "favourites:$owner"
    fun load(): Set<String> = ExercisePicker.canonical(prefs.getStringSet(key, emptySet()).orEmpty()).toSet()
    fun save(values: Set<String>): Boolean = prefs.edit().putStringSet(key, ExercisePicker.canonical(values).toSet()).commit()
}

/** Reusable selector for workouts and future template editor. Selection order is tap order. */
internal class ExercisePickerDialog(
    private val context: Context, private val available: List<String>, private val capacity: Int,
    private val favouritesStore: ExerciseFavourites, private val canUse: () -> Boolean,
    private val onAdd: (List<String>) -> Boolean
) {
    private val visual = StrengthVisuals(context)
    private val picked = linkedSetOf<String>()
    private var favourites = runCatching { favouritesStore.load() }.getOrDefault(emptySet())
    private var recent = emptyList<String>()
    private var recentStatus = "Loading recent exercises…"
    private val search = EditText(context).apply { hint = "Search exercises"; setSingleLine(true); contentDescription = "Search exercises" }
    private val section = Spinner(context)
    private val muscle = Spinner(context)
    private val count = visual.text("",14f,true,true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    private val notice = visual.muted("")
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private lateinit var dialog: AlertDialog
    private fun setup(spinner: Spinner, labels: List<String>) {
        spinner.adapter = ArrayAdapter(context, R.layout.rs_spinner_selected, labels).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { if (::dialog.isInitialized) render() }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }
    fun show(): AlertDialog {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(visual.dp(20),visual.dp(4),visual.dp(20),visual.dp(8))
        }
        panel.addView(search)
        setup(section, ExercisePicker.Section.values().map { it.label }); section.contentDescription = "Exercise list filter";panel.addView(section)
        setup(muscle, listOf("All muscle groups") + MuscleGroup.values().map { it.label }); muscle.contentDescription = "Primary muscle group";panel.addView(muscle)
        panel.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL;gravity = Gravity.CENTER_VERTICAL
            addView(count,LinearLayout.LayoutParams(0,-2,1f))
            addView(visual.button("Clear") { if (canUse()) { picked.clear();render() } })
        });panel.addView(notice)
        val height = minOf(visual.dp(320), (context.resources.displayMetrics.heightPixels * .38f).toInt()).coerceAtLeast(visual.dp(96))
        panel.addView(ScrollView(context).apply { isFillViewport = false;addView(rows, android.widget.FrameLayout.LayoutParams(-1,-2)) }, LinearLayout.LayoutParams(-1,height))
        dialog = MaterialAlertDialogBuilder(context).setTitle("Add exercises").setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create()
        dialog.setOnShowListener {
            dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                if (!canUse()) { dialog.dismiss(); return@setOnClickListener }
                if (picked.isNotEmpty() && onAdd(picked.toList())) dialog.dismiss()
                else notice.text = "Could not add selection. Close and try again; your draft is retained."
            }
            render()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { if (::dialog.isInitialized) render() }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        panel.isFocusableInTouchMode = true;panel.requestFocus()
        dialog.show();return dialog
    }
    fun setRecent(names: List<String>, failed: Boolean = false) {
        recent = ExercisePicker.canonical(names)
        recentStatus = if (failed) "Recent history unavailable; search and favourites still work." else if (recent.isEmpty()) "No recently saved exercises yet." else "Recent exercises from the last 50 saved workouts."
        if (::dialog.isInitialized && dialog.isShowing && canUse()) render()
    }
    private fun updateCount() {
        count.text = "${picked.size}/$capacity selected · selections kept across filters"
        if (::dialog.isInitialized && dialog.isShowing) dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).apply {
            text = if (picked.isEmpty()) "Add" else "Add ${picked.size}"; isEnabled = picked.isNotEmpty() && canUse()
        }
    }
    private fun render() {
        if (!canUse()) return
        val filter = ExercisePicker.Section.values().getOrElse(section.selectedItemPosition) { ExercisePicker.Section.ALL }
        val group = MuscleGroup.values().getOrNull(muscle.selectedItemPosition - 1)
        val visible = ExercisePicker.visible(available,search.text.toString(),favourites,recent,filter,group)
        notice.text = if (filter == ExercisePicker.Section.RECENT) recentStatus else "Tap a star to save a favourite · filters use primary muscles."
        rows.removeAllViews()
        if (visible.isEmpty()) rows.addView(visual.muted("No matching available exercises."))
        for (name in visible) {
            val row = visual.card(rows)
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL;gravity = Gravity.CENTER_VERTICAL }
            val check = MaterialCheckBox(context).apply { text = name;isChecked = name in picked;minHeight = visual.dp(48) }
            check.setOnCheckedChangeListener { _, checked ->
                if (!canUse()) return@setOnCheckedChangeListener
                if (checked && picked.size >= capacity && name !in picked) {
                    check.isChecked = false;notice.text = "Maximum $capacity additional exercises. Deselect one first."
                } else if (checked) picked.add(name) else picked.remove(name)
                updateCount()
            }
            line.addView(check,LinearLayout.LayoutParams(0,-2,1f))
            val star = visual.button(if (name in favourites) "★" else "☆") {
                if (canUse()) {
                    val next = if (name in favourites) favourites - name else favourites + name
                    if (runCatching { favouritesStore.save(next) }.getOrDefault(false)) { favourites = next; render() }
                    else notice.text = "Could not save favourite. Try again."
                }
            }.apply { contentDescription = if (name in favourites) "Remove $name from favourites" else "Add $name to favourites"; minimumWidth = visual.dp(48) }
            line.addView(star,LinearLayout.LayoutParams(visual.dp(56),-2));row.addView(line)
            val primary = StrengthMuscles.of(name)?.direct?.joinToString { it.label }.orEmpty()
            val details = listOfNotNull(primary.takeIf { it.isNotBlank() }, "Recent".takeIf { name in recent }, "Timed".takeIf { ExerciseUnits.timed(name) })
            if (details.isNotEmpty()) row.addView(visual.muted(details.joinToString(" · ")))
        }
        updateCount()
    }
}

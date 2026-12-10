package com.example.repstride

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButtonToggleGroup

/** Hosts the two independent activity forms without destroying their views on tab switches. */
class TrackFragment : Fragment(R.layout.fragment_track_tabs) {
    private var running = false

    companion object {
        private const val ARG_START_RUNNING = "rs_start_running"
        fun startArguments(running: Boolean): Bundle = Bundle().apply {
            putBoolean(ARG_START_RUNNING, running)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        running = savedInstanceState?.getBoolean("rs_running_tab")
            ?: arguments?.getBoolean(ARG_START_RUNNING) ?: false
        val manager = childFragmentManager
        val transaction = manager.beginTransaction().setReorderingAllowed(true)
        if (manager.findFragmentByTag("workout") == null) {
            transaction.add(R.id.rsWorkoutHost, WorkoutFragment(), "workout")
        }
        if (manager.findFragmentByTag("running") == null) {
            transaction.add(R.id.rsRunningHost, RunningFragment().apply {
                arguments = this@TrackFragment.arguments?.let { Bundle(it) }
            }, "running")
        }
        transaction.commitNow()
        val toggle = view.findViewById<MaterialButtonToggleGroup>(R.id.rsTrackToggle)
        fun showMode() {
            view.findViewById<View>(R.id.rsWorkoutHost).visibility = if (running) View.GONE else View.VISIBLE
            view.findViewById<View>(R.id.rsRunningHost).visibility = if (running) View.VISIBLE else View.GONE
        }
        toggle.check(if (running) R.id.rsTabRunning else R.id.rsTabWorkout)
        showMode()
        toggle.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                keyboard?.hideSoftInputFromWindow(view.windowToken, 0)
                view.findFocus()?.clearFocus()
                running = id == R.id.rsTabRunning
                showMode()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("rs_running_tab", running)
    }
}

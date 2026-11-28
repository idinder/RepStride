package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment

class TrackFragment : Fragment(R.layout.fragment_placeholder) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<TextView>(R.id.placeholderTitle).setText(R.string.rs_track_title)
        view.findViewById<TextView>(R.id.placeholderDescription).setText(R.string.rs_track_description)
    }
}

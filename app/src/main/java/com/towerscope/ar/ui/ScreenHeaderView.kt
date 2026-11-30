package com.towerscope.ar.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.towerscope.ar.R

/**
 * Instrument-faceplate screen header: eyebrow, capped title, subtitle and an
 * optional ghost action on the right. The markup lives once in
 * `include_screen_header.xml`; screens only supply their strings.
 */
class ScreenHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    /** Ghost button on the right, gone unless `app:headerAction` is set. */
    val action: MaterialButton

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        LayoutInflater.from(context).inflate(R.layout.include_screen_header, this, true)

        action = findViewById(R.id.headerAction)
        val a = context.obtainStyledAttributes(attrs, R.styleable.ScreenHeaderView)
        try {
            findViewById<TextView>(R.id.headerEyebrow).text =
                a.getText(R.styleable.ScreenHeaderView_headerEyebrow)
            findViewById<TextView>(R.id.headerTitle).text =
                a.getText(R.styleable.ScreenHeaderView_headerTitle)
            findViewById<TextView>(R.id.headerSubtitle).text =
                a.getText(R.styleable.ScreenHeaderView_headerSubtitle)
            action.text = a.getText(R.styleable.ScreenHeaderView_headerAction)
        } finally {
            a.recycle()
        }
        action.visibility = if (action.text.isNullOrEmpty()) GONE else VISIBLE
    }
}

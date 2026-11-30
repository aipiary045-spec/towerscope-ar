package com.towerscope.ar.ui

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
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
 *
 * Tool screens use the defaults. Hubs pass `app:headerTitleSize` /
 * `app:headerTitleSpacing` for their larger title instead of copying the markup.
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
        val eyebrow = findViewById<TextView>(R.id.headerEyebrow)
        val title = findViewById<TextView>(R.id.headerTitle)
        val subtitle = findViewById<TextView>(R.id.headerSubtitle)

        val a = context.obtainStyledAttributes(attrs, R.styleable.ScreenHeaderView)
        try {
            eyebrow.text = a.getText(R.styleable.ScreenHeaderView_headerEyebrow)
            title.text = a.getText(R.styleable.ScreenHeaderView_headerTitle)
            subtitle.text = a.getText(R.styleable.ScreenHeaderView_headerSubtitle)
            action.text = a.getText(R.styleable.ScreenHeaderView_headerAction)

            if (a.hasValue(R.styleable.ScreenHeaderView_headerTitleSize)) {
                title.setTextSize(
                    TypedValue.COMPLEX_UNIT_PX,
                    a.getDimension(R.styleable.ScreenHeaderView_headerTitleSize, title.textSize)
                )
            }
            if (a.hasValue(R.styleable.ScreenHeaderView_headerTitleSpacing)) {
                title.letterSpacing =
                    a.getFloat(R.styleable.ScreenHeaderView_headerTitleSpacing, title.letterSpacing)
            }
            if (a.hasValue(R.styleable.ScreenHeaderView_headerEyebrowColor)) {
                eyebrow.setTextColor(
                    a.getColor(R.styleable.ScreenHeaderView_headerEyebrowColor, 0)
                )
            }
        } finally {
            a.recycle()
        }
        action.visibility = if (action.text.isNullOrEmpty()) GONE else VISIBLE
    }
}

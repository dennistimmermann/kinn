package com.tmrmn.kinn

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

// A white app in its own task, for the probe's screenshots and its switches between apps.
class Plain: Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        setContentView(TextView(this).apply { text="Plain"; textSize=40f; gravity=Gravity.CENTER; setBackgroundColor(Color.WHITE); setTextColor(Color.BLACK) })
    }
}

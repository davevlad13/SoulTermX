package com.soultechnologies.soultermx

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Diagnostic launcher: one line of text, nothing else. */
class DiagStubActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "SoulTerm X shell test"
            textSize = 20f
        })
    }
}

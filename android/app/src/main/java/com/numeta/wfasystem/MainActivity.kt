package com.numeta.wfasystem

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(WfaNativePlugin::class.java)
        super.onCreate(savedInstanceState)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        WfaTrackingState.recordAppInteraction(isKey = false)
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        WfaTrackingState.recordAppInteraction(isKey = true)
        return super.dispatchKeyEvent(event)
    }
}

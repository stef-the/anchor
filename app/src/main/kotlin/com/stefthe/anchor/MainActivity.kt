package com.stefthe.anchor

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.stefthe.anchor.app.AnchorApp
import com.stefthe.anchor.core.Clock

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clock =
            object : Clock {
                override fun elapsedMillis() = SystemClock.elapsedRealtime()

                override fun nowMillis() = System.currentTimeMillis()
            }
        setContent { AnchorApp(this, clock, resumeTick) }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

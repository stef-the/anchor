package com.stefthe.anchor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.stefthe.anchor.app.AnchorApp

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val services = (application as AnchorApplication).services
        setContent { AnchorApp(this, services, resumeTick) }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

package com.glowroutine.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.glowroutine.app.ui.GlowApp
import com.glowroutine.app.ui.theme.GlowRoutineTheme

class MainActivity : ComponentActivity() {
    private val openPlanTomorrowSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAN_TOMORROW, false) == true) {
            openPlanTomorrowSignal.intValue++
        }
        enableEdgeToEdge()
        setContent {
            GlowRoutineTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFFF6F2F6),
                ) {
                    GlowApp(openPlanTomorrowSignal = openPlanTomorrowSignal.intValue)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAN_TOMORROW, false)) {
            openPlanTomorrowSignal.intValue++
        }
    }

    companion object {
        const val EXTRA_OPEN_PLAN_TOMORROW = "extra_open_plan_tomorrow"
    }
}

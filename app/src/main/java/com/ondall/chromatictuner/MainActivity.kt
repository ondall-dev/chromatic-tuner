package com.ondall.chromatictuner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ChromaticTunerApp()
        }
    }
}

@Composable
private fun ChromaticTunerApp() {
    val background = Color(0xFF101114)
    val accent = Color(0xFFA5F36B)

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(background)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "CHROMATIC",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                )
                Text(
                    text = "TUNER",
                    color = accent,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                )
                Spacer(modifier = Modifier.height(48.dp))
                Text(
                    text = "--",
                    color = accent,
                    fontSize = 88.sp,
                    fontWeight = FontWeight.Light
                )
                Text(
                    text = "BUILD SUCCESS",
                    color = Color.White,
                    fontSize = 14.sp,
                    letterSpacing = 3.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Chromatic Tuner v1.0.0",
                    color = Color.Gray,
                    fontSize = 12.sp
                )
            }
        }
    }
}

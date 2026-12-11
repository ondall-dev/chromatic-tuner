package com.ondall.chromatictuner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs

private val Ink = Color(0xFF738488)
private val Panel = Color(0xFFE1DDD7)
private val Raised = Color(0xFFD0D8DA)
private val Paper = Color(0xFF738488)
private val Muted = Color(0xFF738488).copy(alpha = 0.78f)
private val Acid = Color(0xFF738488)
private val Warm = Color(0xFFA6B6BA)
private val Tick = Color(0xFFA6B6BA)
private val CanvasTone = Color(0xFFEFECE7)

class MainActivity : ComponentActivity() {
    private val tuner: TunerViewModel by viewModels()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) tuner.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by tuner.state.collectAsStateWithLifecycle()
            val allowed = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            TunerScreen(
                state = state,
                onListen = {
                    if (state.isListening) tuner.stop()
                    else if (allowed) tuner.start()
                    else permission.launch(Manifest.permission.RECORD_AUDIO)
                },
                onA4 = tuner::setA4,
                onLock = tuner::toggleLock,
                onGate = tuner::setNoiseGate
            )
        }
    }

    override fun onStop() {
        tuner.stop()
        super.onStop()
    }
}

@Composable
private fun TunerScreen(
    state: TunerState,
    onListen: () -> Unit,
    onA4: (Float) -> Unit,
    onLock: () -> Unit,
    onGate: (Float) -> Unit
) {
    var gate by remember { mutableFloatStateOf(0.006f) }
    val inTune = state.frequencyHz != null && abs(state.cents) <= 5.0
    MaterialTheme(colorScheme = darkColorScheme(primary = Acid, onPrimary = Ink, background = Ink, surface = Panel, onSurface = Paper)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(CanvasTone, Color(0xFFE1DDD7), Color(0xFFD0D8DA))))) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("CHROMATIC", color = Paper, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.2.sp)
                        Text("TUNER / FIELD INSTRUMENT", color = Muted, fontSize = 9.sp, letterSpacing = 2.1.sp)
                    }
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFA6B6BA), Color(0xFF738488)))).border(1.dp, Color(0xFFEFECE7).copy(alpha = 0.75f), CircleShape), contentAlignment = Alignment.Center) {
                        Text("C.", color = Acid, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(30.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Eyebrow("LIVE INPUT / CHROMATIC")
                    Text(if (state.isListening) "● LIVE" else "○ STANDBY", color = if (state.isListening) Acid else Muted, fontSize = 10.sp, letterSpacing = 1.8.sp)
                }
                Spacer(Modifier.height(14.dp))
                Card(Modifier.fillMaxWidth().border(1.dp, Brush.linearGradient(listOf(Color(0xFFEFECE7), Color(0xFFA6B6BA).copy(alpha = 0.55f), Color(0xFF738488).copy(alpha = 0.18f))), RoundedCornerShape(26.dp)), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.message.uppercase(), color = if (inTune) Acid else Muted, fontSize = 10.sp, letterSpacing = 1.7.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(state.note, color = if (inTune) Acid else Paper, fontSize = 94.sp, lineHeight = 100.sp, fontWeight = FontWeight.Light, letterSpacing = (-5).sp)
                            if (state.frequencyHz != null) Text(state.octave.toString(), color = Muted, fontSize = 22.sp, modifier = Modifier.padding(start = 5.dp, bottom = 16.dp))
                        }
                        Text(state.frequencyHz?.let { "%.2f Hz".format(it) } ?: "— — —", color = Paper, fontSize = 21.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp)
                        Spacer(Modifier.height(20.dp))
                        CentsMeter(state.cents, state.frequencyHz != null)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Eyebrow("−50¢")
                            Text(if (state.frequencyHz != null) "%+.1f CENTS".format(state.cents) else "WAITING FOR NOTE", color = if (inTune) Acid else Muted, fontSize = 10.sp, letterSpacing = 1.1.sp)
                            Eyebrow("+50¢")
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Metric(Modifier.weight(1f), "TARGET", state.targetHz?.let { "%.2f Hz".format(it) } ?: "—")
                            Metric(Modifier.weight(1f), "CLARITY", if (state.frequencyHz != null) "${(state.clarity * 100).toInt().coerceIn(0, 100)}%" else "—")
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onListen,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (state.isListening) Raised else Acid, contentColor = Color(0xFFEFECE7))
                ) {
                    Text(if (state.isListening) "STOP LISTENING" else "START TUNING", fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(28.dp))
                SectionTitle("REFERENCE", "01 / CALIBRATION")
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth().border(1.dp, Brush.linearGradient(listOf(Color(0xFFEFECE7), Color(0xFFA6B6BA).copy(alpha = 0.55f))), RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(18.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Eyebrow("CONCERT PITCH")
                                Text("A4 reference", color = Paper, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("%.1f Hz".format(state.a4Reference), color = Acid, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                                TextButton(
                                    onClick = { onA4(440f) },
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("↺ 440", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Slider(value = state.a4Reference, onValueChange = onA4, valueRange = 430f..450f, steps = 199)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Eyebrow("430 HZ")
                            Eyebrow("440 = STANDARD")
                            Eyebrow("450 HZ")
                        }
                        Text("Калибровка A4 меняет расчёт всех нот. Шаг — 0,1 Гц.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 12.dp))
                    }
                }

                Spacer(Modifier.height(26.dp))
                SectionTitle("INPUT CONTROL", "02 / RESPONSE")
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.padding(18.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Eyebrow("MICROPHONE")
                                Text("Noise gate", color = Paper, fontSize = 17.sp)
                            }
                            Text("%.3f".format(gate), color = Acid, fontSize = 17.sp)
                        }
                        Slider(value = gate, onValueChange = { gate = it; onGate(it) }, valueRange = 0.001f..0.04f)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Eyebrow("MORE SENSITIVE")
                            Eyebrow("LESS BACKGROUND")
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text("Note hold", color = Paper, fontSize = 15.sp)
                                Text("Удерживать последнее значение", color = Muted, fontSize = 11.sp)
                            }
                            Switch(checked = state.locked, onCheckedChange = { onLock() })
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("CHROMATIC TUNER", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                    Text("ENGINE / YIN • 44.1 KHZ", color = Muted, fontSize = 9.sp)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun CentsMeter(cents: Double, active: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(76.dp)) {
        val center = size.width / 2f
        val base = size.height - 8.dp.toPx()
        val width = size.width * 0.44f
        for (i in 0..40) {
            val x = center + ((i - 20) / 20f) * width
            val major = i % 5 == 0
            drawLine(if (i == 20) Acid else Tick, Offset(x, base - if (major) 28.dp.toPx() else 15.dp.toPx()), Offset(x, base), if (major) 2.dp.toPx() else 1.dp.toPx(), cap = StrokeCap.Round)
        }
        if (active) {
            val x = center + (cents / 50.0).coerceIn(-1.0, 1.0).toFloat() * width
            val color = if (abs(cents) <= 5.0) Acid else Warm
            drawLine(color, Offset(x, 2.dp.toPx()), Offset(x, base + 2.dp.toPx()), 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(color, 4.dp.toPx(), Offset(x, 5.dp.toPx()))
        }
    }
}

@Composable
private fun Metric(modifier: Modifier, label: String, value: String) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(0xFFEFECE7), Color(0xFFD0D8DA)))).border(1.dp, Color(0xFF738488).copy(alpha = 0.18f), RoundedCornerShape(18.dp)).padding(horizontal = 13.dp, vertical = 12.dp)) {
        Eyebrow(label)
        Spacer(Modifier.height(5.dp))
        Text(value, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionTitle(title: String, index: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Paper, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.8.sp)
        Text(index, color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun Eyebrow(value: String) {
    Text(value, color = Muted, fontSize = 9.sp, letterSpacing = 1.45.sp, fontWeight = FontWeight.Medium)
}

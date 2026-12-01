package com.dimm.aigraphics

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF080B12)
private val SurfaceDark = Color(0xFF121927)
private val Accent = Color(0xFF8B6CFF)

class MainActivity : ComponentActivity() {
    private external fun nativeGpuInfo(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
        val gpu = if (nativeEngineReady) {
            runCatching { nativeGpuInfo() }.getOrElse { "Falha na consulta Vulkan: ${it.javaClass.simpleName}" }
        } else {
            "Biblioteca nativa indisponível"
        }
        setContent { DimmGraphicsApp(deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} · SoC $soc", gpuInfo = gpu) }
    }

    companion object {
        private val nativeEngineReady: Boolean = runCatching {
            System.loadLibrary("dimm_graphics")
            true
        }.getOrDefault(false)
    }
}

@Composable
private fun DimmGraphicsApp(deviceInfo: String, gpuInfo: String) {
    var profile by remember { mutableStateOf("Equilibrado") }
    var superResolution by remember { mutableStateOf(true) }
    var sharpening by remember { mutableStateOf(true) }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Background, surface = SurfaceDark)) {
        Surface(Modifier.fillMaxSize(), color = Background) {
            Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("DIMM", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("AI GRAPHICS", color = Accent, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Neural rendering laboratory · Android", color = Color.LightGray, fontSize = 13.sp)
                }
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("DEVICE & GPU", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(deviceInfo, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(gpuInfo, color = Color.LightGray, fontSize = 12.sp)
                    }
                }
                Text("RENDERING PROFILE", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Leve", "Equilibrado", "Pesado").forEach {
                        FilterChip(selected = profile == it, onClick = { profile = it }, label = { Text(it) })
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("EXPERIMENTAL PIPELINE", color = Color.White, fontWeight = FontWeight.Bold)
                        FeatureSwitch("Super Resolution", "Spatial reconstruction prototype", superResolution) { superResolution = it }
                        HorizontalDivider(color = Color(0xFF283246))
                        FeatureSwitch("Adaptive Sharpening", "Edge detail control prototype", sharpening) { sharpening = it }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("ENGINE FOUNDATION · 0.1.0", color = Color(0xFF8B96AA), fontSize = 10.sp)
                Text("Prototype controls only: no game frames are modified yet.", color = Color(0xFF8B96AA), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun FeatureSwitch(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color.LightGray, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

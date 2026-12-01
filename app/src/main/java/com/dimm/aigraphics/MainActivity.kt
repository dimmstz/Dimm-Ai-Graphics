package com.dimm.aigraphics

import android.app.ActivityManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF080B12)
private val SurfaceDark = Color(0xFF121927)
private val Accent = Color(0xFF9A7BFF)
private val Muted = Color(0xFF9BA8BC)

private data class GpuReport(
    val available: Boolean,
    val name: String,
    val vendor: String,
    val api: String,
    val maxImage2D: String,
    val computeInvocations: String,
    val graphicsQueue: Boolean,
    val computeQueue: Boolean,
    val detail: String
) {
    val family: String
        get() = when {
            vendor.equals("Qualcomm", true) || name.contains("Adreno", true) -> "Adreno"
            vendor.equals("ARM", true) || name.contains("Mali", true) -> "Mali"
            name.contains("PowerVR", true) -> "PowerVR"
            else -> "GPU não classificada"
        }

    companion object {
        fun parse(raw: String): GpuReport {
            val values = raw.lineSequence().mapNotNull {
                val index = it.indexOf('=')
                if (index <= 0) null else it.substring(0, index) to it.substring(index + 1)
            }.toMap()
            val available = values["status"] == "available"
            val name = values["name"] ?: "Vulkan não detectado"
            val vendor = values["vendor"] ?: "Desconhecido"
            val api = values["api"] ?: "—"
            val image = values["max_image_2d"] ?: "—"
            val compute = values["compute_invocations"] ?: "—"
            val graphics = values["graphics_queue"] == "yes"
            val computeQueue = values["compute_queue"] == "yes"
            val detail = if (available) {
                "Driver " + (values["driver_version"] ?: "—") + " · " +
                    (values["device_count"] ?: "1") + " GPU(s) · Compute shared " +
                    (values["compute_shared_memory"] ?: "—") + " bytes"
            } else {
                values["error"] ?: "Vulkan indisponível neste dispositivo."
            }
            return GpuReport(available, name, vendor, api, image, compute, graphics, computeQueue, detail)
        }
    }
}

class MainActivity : ComponentActivity() {
    private external fun nativeGpuInfo(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
        val memoryClass = (getSystemService(ACTIVITY_SERVICE) as ActivityManager).memoryClass
        val rawGpu = if (nativeEngineReady) {
            runCatching { nativeGpuInfo() }.getOrElse {
                "status=unavailable\nerror=" + it.javaClass.simpleName
            }
        } else {
            "status=unavailable\nerror=native_library_unavailable"
        }
        val report = GpuReport.parse(rawGpu)
        val device = Build.MANUFACTURER + " " + Build.MODEL
        val memoryInfo = memoryClass.toString() + " MB heap class · " +
            (Build.SUPPORTED_ABIS.firstOrNull() ?: "ABI desconhecida")
        setContent {
            DimmGraphicsApp(device, soc, memoryInfo, report)
        }
    }

    companion object {
        private val nativeEngineReady: Boolean = runCatching {
            System.loadLibrary("dimm_graphics")
            true
        }.getOrDefault(false)
    }
}

@Composable
private fun DimmGraphicsApp(deviceInfo: String, socInfo: String, memoryInfo: String, gpu: GpuReport) {
    var profile by remember { mutableStateOf("Equilibrado") }
    var experimentalUpscale by remember { mutableStateOf(false) }
    var experimentalSharpen by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Background, surface = SurfaceDark)) {
        Surface(Modifier.fillMaxSize(), color = Background) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("DIMM", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("AI GRAPHICS", color = Accent, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Mobile rendering research platform", color = Muted, fontSize = 13.sp)
                }

                InfoCard("DISPOSITIVO") {
                    Text(deviceInfo, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("SoC: " + socInfo, color = Muted, fontSize = 13.sp)
                    Text(memoryInfo, color = Muted, fontSize = 12.sp)
                }

                InfoCard("GPU · VULKAN PROBE") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(if (gpu.available) "VULKAN ATIVO" else "VULKAN INDISPONÍVEL", gpu.available)
                        StatusPill(gpu.family, gpu.available)
                    }
                    Text(gpu.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(gpu.vendor + " · Vulkan " + gpu.api, color = Muted, fontSize = 12.sp)
                    Text(gpu.detail, color = Muted, fontSize = 11.sp)
                    HorizontalDivider(color = Color(0xFF283246))
                    Text("Fila gráfica: " + yesNo(gpu.graphicsQueue) + " · Fila compute: " + yesNo(gpu.computeQueue), color = Muted, fontSize = 12.sp)
                    Text("Limite de textura 2D: " + gpu.maxImage2D + " px · Compute invocations: " + gpu.computeInvocations, color = Muted, fontSize = 11.sp)
                }

                InfoCard("PERFIL DE HARDWARE") {
                    Text("Configuração de referência; ainda não altera jogos externos.", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Leve", "Equilibrado", "Pesado").forEach {
                            FilterChip(selected = profile == it, onClick = { profile = it }, label = { Text(it, fontSize = 11.sp) })
                        }
                    }
                    Text(
                        when (profile) {
                            "Leve" -> "Prioridade: baixo consumo, cargas menores e compatibilidade."
                            "Pesado" -> "Prioridade: qualidade visual e testes de maior carga."
                            else -> "Prioridade: equilíbrio entre qualidade, estabilidade e consumo."
                        },
                        color = Muted,
                        fontSize = 12.sp
                    )
                }

                InfoCard("PIPELINE EXPERIMENTAL") {
                    FeatureSwitch("Spatial upscaling", "Interface de teste · shader ainda não conectado", experimentalUpscale) { experimentalUpscale = it }
                    HorizontalDivider(color = Color(0xFF283246))
                    FeatureSwitch("Adaptive sharpening", "Interface de teste · shader ainda não conectado", experimentalSharpen) { experimentalSharpen = it }
                }

                Text(
                    "ENGINE 0.2.0 · GPU CAPABILITY DETECTION\nNenhum frame de jogo é capturado ou modificado nesta versão.",
                    color = Muted,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            content()
        }
    }
}

@Composable
private fun StatusPill(label: String, positive: Boolean) {
    Surface(
        color = if (positive) Color(0xFF173B35) else Color(0xFF48252C),
        shape = RoundedCornerShape(50)
    ) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FeatureSwitch(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private fun yesNo(value: Boolean) = if (value) "sim" else "não"

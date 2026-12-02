package com.dimm.aigraphics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

private val LabBg = Color(0xFF080B12)
private val LabSurface = Color(0xFF121927)
private val LabAccent = Color(0xFF9A7BFF)
private val LabMuted = Color(0xFF9BA8BC)

class GraphicsLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GraphicsLabScreen(onBack = { finish() }) }
    }
}

@Composable
private fun GraphicsLabScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var processed by remember { mutableStateOf<Bitmap?>(null) }
    var strength by remember { mutableFloatStateOf(0.35f) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Selecione uma imagem para começar.") }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var benchmarkResult by remember { mutableStateOf("Benchmark ainda não executado.") }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching { decodeSafeBitmap(context, uri) }.getOrNull()
                }
                original = decoded
                processed = null
                status = if (decoded == null) "Não foi possível abrir esta imagem." else
                    "Imagem carregada: ${decoded.width} × ${decoded.height}. Pronta para processamento."
                busy = false
            }
        }
    }

    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
        val bitmap = processed
        if (uri != null && bitmap != null) {
            busy = true
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Falha ao codificar PNG" }
                        } ?: error("Não foi possível abrir o destino")
                    }.isSuccess
                }
                status = if (saved) "Imagem processada salva com sucesso." else "Falha ao salvar a imagem."
                busy = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = LabAccent, background = LabBg, surface = LabSurface)) {
        Column(
            Modifier.fillMaxSize().background(LabBg).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text("DIMM GRAPHICS LAB", color = LabAccent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                    Text("Processamento de imagem", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = LabSurface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("FILTRO ESPACIAL NATIVO", color = Color(0xFF52D6D0), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("Nitidez adaptável", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Processa a imagem no Vulkan Compute da GPU quando disponível; em caso de falha, usa o filtro C++ na CPU. Não altera jogos ou outros aplicativos.", color = LabMuted, fontSize = 12.sp)
                    Text("Perfil de processamento", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Leve" to 0.20f, "Equilibrado" to 0.45f, "Intenso" to 0.75f).forEach { (name, value) ->
                            FilterChip(
                                selected = kotlin.math.abs(strength - value) < 0.001f,
                                onClick = { strength = value },
                                label = { Text(name, fontSize = 10.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text("Intensidade personalizada: ${(strength * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Slider(value = strength, onValueChange = { strength = it }, valueRange = 0f..1f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickImage.launch("image/*") }, enabled = !busy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Escolher imagem")
                        }
                        Button(
                            onClick = {
                                val source = original ?: return@Button
                                busy = true
                                processed = null
                                scope.launch {
                                    val result = withContext(Dispatchers.Default) {
                                        runCatching {
                                            val pixels = IntArray(source.width * source.height)
                                            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                                            var output: IntArray? = null
                                            val duration = measureTimeMillis {
                                                output = NativeImageProcessor.nativeSharpenArgb(
                                                    pixels, source.width, source.height, strength
                                                )
                                            }
                                            val outputPixels = output ?: error("O filtro nativo rejeitou a imagem.")
                                            val bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                                            bitmap.setPixels(outputPixels, 0, source.width, 0, 0, source.width, source.height)
                                            bitmap to duration
                                        }
                                    }
                                    if (result.isSuccess) {
                                        processed = result.getOrThrow().first
                                        elapsedMs = result.getOrThrow().second
                                        status = "Processamento concluído em ${elapsedMs} ms · ${NativeImageProcessor.nativeLastBackend()}."
                                    } else {
                                        status = "Falha no processamento: ${result.exceptionOrNull()?.message ?: "erro nativo"}"
                                    }
                                    busy = false
                                }
                            },
                            enabled = original != null && !busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Processar")
                        }
                    }
                }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = LabAccent)

            Card(colors = CardDefaults.cardColors(containerColor = LabSurface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DESEMPENHO NATIVO", color = Color(0xFF52D6D0), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("Benchmark do backend gráfico", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Mede o backend real selecionado (Vulkan Compute ou fallback C++) em uma imagem 512 × 512. Não é FPS de jogos.", color = LabMuted, fontSize = 11.sp)
                    Text(benchmarkResult, color = Color.White, fontSize = 12.sp)
                    OutlinedButton(
                        onClick = {
                            busy = true
                            benchmarkResult = "Executando aquecimento e 5 medições…"
                            scope.launch {
                                val result = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val width = 512
                                        val height = 512
                                        val pixels = IntArray(width * height) { index ->
                                            val x = index % width
                                            val y = index / width
                                            val r = (x * 255 / (width - 1)) and 0xFF
                                            val g = (y * 255 / (height - 1)) and 0xFF
                                            val b = ((x xor y) * 255 / (width - 1)) and 0xFF
                                            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                                        }
                                        repeat(2) { NativeImageProcessor.nativeSharpenArgb(pixels, width, height, 0.45f) ?: error("Falha no aquecimento nativo") }
                                        val samples = LongArray(5) {
                                            val start = System.nanoTime()
                                            NativeImageProcessor.nativeSharpenArgb(pixels, width, height, 0.45f) ?: error("Falha no filtro nativo")
                                            (System.nanoTime() - start) / 1_000_000L
                                        }.sorted()
                                        val median = samples[samples.size / 2].coerceAtLeast(1L)
                                        val mpix = (width.toDouble() * height / 1_000_000.0) / (median / 1000.0)
                                        "${NativeImageProcessor.nativeLastBackend()}: ${"%.2f".format(java.util.Locale.US, mpix)} MPixels/s · mediana ${median} ms (5 execuções)."
                                    }
                                }
                                benchmarkResult = result.getOrElse { "Benchmark falhou: ${it.message ?: "erro nativo"}" }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Executar benchmark") }
                }
            }

            Text(status, color = LabMuted, fontSize = 12.sp)

            original?.let { source ->
                Text("ORIGINAL", color = LabMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                ImagePreview(source)
            }
            processed?.let { output ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("RESULTADO", color = Color(0xFF52D6D0), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                    Text("${elapsedMs} ms", color = LabMuted, fontSize = 11.sp)
                }
                ImagePreview(output)
                Button(onClick = { saveImage.launch("dimm-enhanced-${System.currentTimeMillis()}.png") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Salvar PNG")
                }
            }

            Text("Limite técnico: o filtro é real e funciona sobre imagens abertas pelo DIMM. Para modificar frames de jogos externos é necessária uma integração suportada pelo próprio jogo, sistema ou driver; o Android não permite a um app comum injetar shaders em outro processo.", color = LabMuted, fontSize = 10.sp, lineHeight = 15.sp)
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ImagePreview(bitmap: Bitmap) {
    Card(colors = CardDefaults.cardColors(containerColor = LabSurface), shape = RoundedCornerShape(16.dp)) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Prévia da imagem",
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
            contentScale = ContentScale.Fit
        )
    }
}

private fun decodeSafeBitmap(context: android.content.Context, uri: Uri): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        ?: error("Não foi possível ler a imagem")
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Arquivo de imagem inválido" }
    val sample = maxOf(1, Integer.highestOneBit(maxOf(bounds.outWidth, bounds.outHeight) / 1600))
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: error("Falha ao decodificar imagem")
}

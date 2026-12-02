package com.dimm.aigraphics

import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Background = Color(0xFF080B12)
private val SurfaceDark = Color(0xFF121927)
private val SurfaceRaised = Color(0xFF192337)
private val Accent = Color(0xFF9A7BFF)
private val Cyan = Color(0xFF52D6D0)
private val Muted = Color(0xFF9BA8BC)

private data class GameEntry(
    val packageName: String,
    val label: String,
    val isGame: Boolean,
    val icon: androidx.compose.ui.graphics.ImageBitmap
)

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

    private var installedApps by mutableStateOf<List<GameEntry>>(emptyList())
    private var scanning by mutableStateOf(true)
    private var favorites by mutableStateOf<Set<String>>(emptySet())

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
        favorites = getSharedPreferences("dimm_library", MODE_PRIVATE)
            .getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

        setContent {
            DimmGraphicsApp(
                deviceInfo = device,
                socInfo = soc,
                memoryInfo = memoryInfo,
                gpu = report,
                apps = installedApps,
                scanning = scanning,
                favorites = favorites,
                onRefresh = ::refreshApps,
                onLaunch = ::launchApp,
                onToggleFavorite = ::toggleFavorite,
                onOpenGraphicsLab = { startActivity(Intent(this, GraphicsLabActivity::class.java)) }
            )
        }
        refreshApps()
    }

    private fun refreshApps() {
        scanning = true
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    packageManager.getInstalledApplications(0)
                        .asSequence()
                        .filter { it.packageName != packageName }
                        .mapNotNull { info ->
                            val launchIntent = packageManager.getLaunchIntentForPackage(info.packageName)
                                ?: return@mapNotNull null
                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            val label = packageManager.getApplicationLabel(info).toString()
                            val icon = packageManager.getApplicationIcon(info).toImageBitmap()
                            GameEntry(
                                packageName = info.packageName,
                                label = label,
                                isGame = info.category == ApplicationInfo.CATEGORY_GAME,
                                icon = icon
                            )
                        }
                        .sortedWith(compareByDescending<GameEntry> { it.isGame }.thenBy { it.label.lowercase() })
                        .toList()
                }.getOrDefault(emptyList())
            }
            installedApps = result
            scanning = false
        }
    }

    private fun launchApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            Toast.makeText(this, "Este aplicativo não possui uma atividade de inicialização.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "Não foi possível iniciar o jogo: ${it.localizedMessage ?: "erro desconhecido"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleFavorite(packageName: String) {
        favorites = if (packageName in favorites) favorites - packageName else favorites + packageName
        getSharedPreferences("dimm_library", MODE_PRIVATE).edit()
            .putStringSet("favorites", favorites).apply()
    }

    companion object {
        private val nativeEngineReady: Boolean = runCatching {
            System.loadLibrary("dimm_graphics")
            true
        }.getOrDefault(false)
    }
}

private fun Drawable.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap {
    val width = intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(192) ?: 96
    val height = intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(192) ?: 96
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, width, height)
    draw(canvas)
    return bitmap.asImageBitmap()
}

@Composable
private fun DimmGraphicsApp(
    deviceInfo: String,
    socInfo: String,
    memoryInfo: String,
    gpu: GpuReport,
    apps: List<GameEntry>,
    scanning: Boolean,
    favorites: Set<String>,
    onRefresh: () -> Unit,
    onLaunch: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenGraphicsLab: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("Jogos") }
    var query by remember { mutableStateOf("") }

    val visibleApps = remember(apps, selectedTab, query, favorites) {
        apps.filter { app ->
            val matchesTab = when (selectedTab) {
                "Jogos" -> app.isGame
                "Favoritos" -> app.packageName in favorites
                else -> true
            }
            matchesTab && (query.isBlank() || app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true))
        }
    }
    val gameCount = apps.count { it.isGame }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Background, surface = SurfaceDark)) {
        Surface(Modifier.fillMaxSize(), color = Background) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        Box(
                            Modifier.size(46.dp).background(
                                Brush.linearGradient(listOf(Accent, Cyan)),
                                RoundedCornerShape(15.dp)
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = Color(0xFF071019), modifier = Modifier.size(27.dp))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("DIMM", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                            Text("AI GRAPHICS", color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        }
                    }
                    Surface(color = Color(0xFF172B2D), shape = CircleShape) {
                        Text("GAME HUB", Modifier.padding(horizontal = 11.dp, vertical = 7.dp), color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sua biblioteca.", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("Encontre e abra seus jogos em um só lugar.", color = Muted, fontSize = 13.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("JOGOS", gameCount.toString(), Icons.Filled.SportsEsports, Modifier.weight(1f))
                    StatCard("APPS", apps.size.toString(), Icons.Filled.Apps, Modifier.weight(1f))
                    StatCard("GPU", gpu.family, Icons.Filled.Refresh, Modifier.weight(1f))
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(if (gpu.available) "GPU DETECTADA" else "DIAGNÓSTICO DA GPU", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Text(gpu.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${gpu.vendor} · Vulkan ${gpu.api} · ${deviceInfo}", color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Compute: ${if (gpu.computeQueue) "disponível" else "não disponível"} · Gráficos: ${if (gpu.graphicsQueue) "disponível" else "não disponível"}",
                                color = if (gpu.computeQueue) Cyan else Muted,
                                fontSize = 10.sp
                            )
                            Text(
                                if (gpu.available) "Imagem máx. ${gpu.maxImage2D}px · Grupo compute ${gpu.computeInvocations} invocações · ${gpu.detail}"
                                else gpu.detail,
                                color = Muted,
                                fontSize = 9.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(color = if (gpu.available) Color(0xFF173B35) else Color(0xFF48252C), shape = CircleShape) {
                            Text(if (gpu.available) "ATIVA" else "N/D", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Button(
                    onClick = onOpenGraphicsLab,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF26314A))
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = Cyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Abrir DIMM Graphics Lab", color = Color.White, fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Buscar jogo ou aplicativo", color = Muted) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Muted) },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = Color(0xFF283246),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Accent
                    )
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("Jogos", "Todos", "Favoritos").forEach { tab ->
                            FilterChip(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                label = { Text(tab, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF302650),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !scanning) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Atualizar biblioteca", tint = if (scanning) Muted else Cyan)
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (selectedTab) {
                            "Jogos" -> "SEUS JOGOS"
                            "Favoritos" -> "FAVORITOS"
                            else -> "APLICATIVOS INSTALADOS"
                        },
                        color = Muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Spacer(Modifier.weight(1f))
                    Text("${visibleApps.size} itens", color = Muted, fontSize = 10.sp)
                }

                if (scanning) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = Accent)
                            Text("Analisando aplicativos instalados…", color = Muted, fontSize = 12.sp)
                        }
                    }
                } else if (visibleApps.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = Muted, modifier = Modifier.size(42.dp))
                            Text(
                                if (selectedTab == "Jogos") "Nenhum jogo foi identificado." else "Nenhum aplicativo encontrado.",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text("Use Atualizar ou confira a aba Todos.", color = Muted, fontSize = 11.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(visibleApps, key = { it.packageName }) { app ->
                            GameTile(
                                app = app,
                                favorite = app.packageName in favorites,
                                onLaunch = { onLaunch(app.packageName) },
                                onFavorite = { onToggleFavorite(app.packageName) }
                            )
                        }
                    }
                }

                Text(
                    "PERFIL DE GPU: ${gpu.family}  ·  ${socInfo}  ·  ${memoryInfo}\nO launcher abre o jogo original. Pós-processamento de jogos externos ainda depende de integração compatível com Android/jogo/driver.",
                    color = Muted,
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun GameTile(app: GameEntry, favorite: Boolean, onLaunch: () -> Unit, onFavorite: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Image(
                bitmap = app.icon,
                contentDescription = "Ícone de ${app.label}",
                modifier = Modifier.size(48.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (app.isGame) "JOGO · ${app.packageName}" else "APLICATIVO · ${app.packageName}", color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (app.isGame) {
                    Text("Detectado como jogo pelo Android", color = Cyan, fontSize = 9.sp)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onFavorite, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (favorite) "Remover dos favoritos" else "Adicionar aos favoritos",
                        tint = if (favorite) Color(0xFFFFD166) else Muted,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Button(
                    onClick = onLaunch,
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Abrir", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

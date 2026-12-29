package com.sincro.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.sincro.launcher.data.*
import com.sincro.launcher.module.ModuleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SettingsActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContent {
            SettingsScreen(
                prefs = prefs,
                resumeTick = resumeTick,
                back = { finish() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

@Composable
private fun SettingsScreen(
    prefs: Prefs,
    resumeTick: Int,
    back: () -> Unit
) {
    val context = LocalContext.current
    val dark = when (prefs.theme) {
        LauncherTheme.LIGHT -> false
        LauncherTheme.DARK -> true
        LauncherTheme.SYSTEM -> isSystemInDarkTheme()
    }
    val foreground = if (dark) Color.White else Color(0xFF192238)
    val background = if (dark) Color(0xFF111725) else Color(0xFFF0F3F9)
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    val batteryExempt = remember(resumeTick) {
        runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    SideEffect { configureSystemBars(context, dark) }

    val appCount by produceState(initialValue = 0, key1 = resumeTick) {
        value = withContext(Dispatchers.IO) {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            runCatching {
                context.packageManager.queryIntentActivities(
                    launcherIntent,
                    PackageManager.MATCH_ALL
                ).mapNotNull { it.activityInfo?.packageName }
                    .distinct()
                    .count { it != context.packageName }
            }.getOrDefault(0)
        }
    }

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            background,
                            if (dark) Color(0xFF1C2940) else Color(0xFFDCE5F4)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = back) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = foreground)
                }
                Text(
                    "Ajustes",
                    color = foreground,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Section("Personalización") {
                ChoiceRow(
                    title = "Tamaño de grilla",
                    options = GridSize.values().map { it.label },
                    selected = prefs.grid.label
                ) { value ->
                    prefs.updateGrid(GridSize.values().first { it.label == value })
                }
                SwitchRow("Ocultar etiquetas", prefs.hideLabels, prefs::updateHideLabels)
                SwitchRow("Fondo translúcido del dock", prefs.dockBlur, prefs::updateDockBlur)
                ChoiceRow(
                    title = "Tamaño de iconos",
                    options = IconSize.values().map { it.label },
                    selected = prefs.iconSize.label
                ) { value ->
                    prefs.updateIconSize(IconSize.values().first { it.label == value })
                }
                ChoiceRow(
                    title = "Tema",
                    options = listOf("Sistema", "Claro", "Oscuro"),
                    selected = when (prefs.theme) {
                        LauncherTheme.SYSTEM -> "Sistema"
                        LauncherTheme.LIGHT -> "Claro"
                        LauncherTheme.DARK -> "Oscuro"
                    }
                ) { value ->
                    prefs.updateTheme(
                        when (value) {
                            "Claro" -> LauncherTheme.LIGHT
                            "Oscuro" -> LauncherTheme.DARK
                            else -> LauncherTheme.SYSTEM
                        }
                    )
                }
                Text(
                    "El fondo de inicio utiliza el wallpaper actual del sistema.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Section("Launcher predeterminado") {
                val defaultHome = remember(resumeTick) { isDefaultHome(context) }
                Text(
                    if (defaultHome) {
                        "${BuildConfig.APP_LABEL} está configurado como aplicación de inicio."
                    } else {
                        "${BuildConfig.APP_LABEL} todavía no es la aplicación de inicio predeterminada."
                    }
                )
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                        }.recoverCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Elegir launcher predeterminado")
                }
            }

            Section("Batería") {
                Text(
                    "${BuildConfig.APP_LABEL} no necesita ejecutarse en segundo plano para sus funciones actuales. " +
                        "La exención es opcional y no se solicita al iniciar la aplicación."
                )
                Text(
                    if (batteryExempt) "Estado: exención concedida" else "Estado: optimización activa"
                )
                OutlinedButton(
                    onClick = {
                        val request = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(request) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    )
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Gestionar optimización de batería")
                }
            }

            Section("Módulos") {
                val modules = ModuleRegistry.list()
                if (modules.isEmpty()) {
                    Text("No hay módulos instalados")
                } else {
                    modules.forEach { module ->
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)
                        ) {
                            Text(module.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                module.description,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                            runCatching { module.status(context) }.getOrNull()?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall)
                            }
                            val moduleIntent = runCatching { module.openIntent(context) }.getOrNull()
                            if (moduleIntent != null) {
                                TextButton(
                                    onClick = {
                                        runCatching { context.startActivity(moduleIntent) }
                                    }
                                ) { Text("Abrir módulo") }
                            }
                        }
                    }
                }
            }

            Section("Diagnóstico") {
                val versionName = remember {
                    runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: "desconocida"
                }
                Text("Versión: $versionName")
                Text("applicationId: ${BuildConfig.APP_ID}")
                Text("Aplicaciones visibles: $appCount")
                Text("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                Text("Consulta global de paquetes: no solicitada")
                val metrics = context.resources.displayMetrics
                Text("Pantalla: ${metrics.widthPixels} × ${metrics.heightPixels} px")
            }

            Section("Acerca de") {
                Text("${BuildConfig.APP_LABEL} · Launcher Android")
                Text(
                    "Diseñado para funcionar localmente, sin cuenta, conexión ni servicios remotos.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun isDefaultHome(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
            return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
        }
    }

    val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val resolved = context.packageManager.resolveActivity(
        homeIntent,
        PackageManager.MATCH_DEFAULT_ONLY
    )
    return resolved?.activityInfo?.packageName == context.packageName
}

@Composable
private fun Section(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        Text(
            title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 3.dp, bottom = 8.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    change: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = change)
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    options: List<String>,
    selected: String,
    change: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            options.forEach { value ->
                FilterChip(
                    selected = selected == value,
                    onClick = { change(value) },
                    label = { Text(value, fontSize = 11.sp) }
                )
            }
        }
    }
}

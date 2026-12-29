package com.sincro.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.sincro.launcher.data.*
import com.sincro.launcher.module.ModuleRegistry

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SettingsScreen(Prefs(this)) { finish() } }
    }
}

@Composable
private fun SettingsScreen(prefs: Prefs, back: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val appCount = remember { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL).size }
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    var batteryExempt by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    val dark = prefs.theme != LauncherTheme.LIGHT
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, null) }
                Text("Ajustes", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            }
            Section("Personalización") {
                ChoiceRow("Tamaño de grilla", GridSize.values().map { it.label }, prefs.grid.label) { value ->
                    prefs.setGrid(GridSize.values().first { it.label == value })
                }
                SwitchRow("Ocultar etiquetas", prefs.hideLabels, prefs::setHideLabels)
                SwitchRow("Blur / fondo del dock", prefs.dockBlur, prefs::setDockBlur)
                ChoiceRow("Tamaño de iconos", IconSize.values().map { it.label }, prefs.iconSize.label) { value ->
                    prefs.setIconSize(IconSize.values().first { it.label == value })
                }
                ChoiceRow("Tema", listOf("Sistema", "Claro", "Oscuro"), when (prefs.theme) {
                    LauncherTheme.SYSTEM -> "Sistema"; LauncherTheme.LIGHT -> "Claro"; LauncherTheme.DARK -> "Oscuro"
                }) { value -> prefs.setTheme(when (value) {
                    "Claro" -> LauncherTheme.LIGHT; "Oscuro" -> LauncherTheme.DARK; else -> LauncherTheme.SYSTEM
                }) }
            }
            Section("Predeterminado") {
                Text(if (isDefaultHome(context)) "Sincro es tu launcher predeterminado" else "Sincro no es el predeterminado")
                Button(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                        .recoverCatching { context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }
                }) { Text("Elegir launcher predeterminado") }
            }
            Section("Rendimiento") {
                Text("La exención de batería es opcional y solo se solicita desde este botón.")
                Text(if (batteryExempt) "Exención concedida" else "Sin exención")
                Button(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}"))) }
                }) { Text("Configurar optimización de batería") }
            }
            Section("Módulos") {
                val modules = ModuleRegistry.list()
                if (modules.isEmpty()) Text("No hay módulos registrados.")
                modules.forEach { module ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(module.title, fontWeight = FontWeight.SemiBold)
                        Text(module.description, style = MaterialTheme.typography.bodySmall)
                        module.status(context)?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                        TextButton(onClick = { module.openIntent(context)?.let(context::startActivity) }) { Text("Abrir") }
                    }
                }
            }
            Section("Diagnóstico") {
                Text("Versión: 1.0")
                Text("applicationId: ${BuildConfig.APP_ID}")
                Text("Apps visibles: $appCount")
                Text("Consulta global de paquetes: no solicitada")
                val metrics = context.resources.displayMetrics
                Text("Pantalla: ${metrics.widthPixels} × ${metrics.heightPixels} px")
            }
            Section("Acerca de") { Text("Sincro · Launcher Android") }
        }
    }
}

private fun isDefaultHome(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val resolve = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
    return resolve?.activityInfo?.packageName == context.packageName
}

@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}
@Composable private fun SwitchRow(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f)); Switch(checked, change)
    }
}
@Composable private fun ChoiceRow(title: String, options: List<String>, selected: String, change: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEach { value ->
                FilterChip(selected == value, onClick = { change(value) }, label = { Text(value, fontSize = 11.sp) })
            }
        }
    }
}

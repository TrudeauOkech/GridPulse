package io.gridpulse.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect

private val Background = Color(0xFF0B0F14)
private val Surface = Color(0xFF141B24)
private val Muted = Color(0xFF8A97A6)
private val Red = Color(0xFFFF5A4E)
private val Green = Color(0xFF3DDC97)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Red,
                    background = Background,
                    surface = Surface,
                    onPrimary = Color.White,
                ),
            ) {
                Box(Modifier.fillMaxSize().background(Background).safeDrawingPadding()) {
                    HomeScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    var monitoring by remember { mutableStateOf(prefs.monitoring) }
    var lossReported by remember { mutableStateOf(prefs.lossReported) }
    var cell by remember { mutableStateOf(prefs.cell) }
    var demoMode by remember { mutableStateOf(prefs.demoMode) }
    var serverUrl by remember { mutableStateOf(prefs.serverUrl) }
    var activity by remember { mutableStateOf(prefs.activity) }
    var locating by remember { mutableStateOf(false) }
    var batteryExempt by remember { mutableStateOf(isIgnoringBatteryOptimisations(context)) }

    DisposableEffect(Unit) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            monitoring = prefs.monitoring
            lossReported = prefs.lossReported
            cell = prefs.cell
            activity = prefs.activity
        }
        prefs.registerListener(listener)
        onDispose { prefs.unregisterListener(listener) }
    }

    fun locate() {
        locating = true
        LocationCell.refresh(context) { result ->
            locating = false
            if (result != null) cell = result
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true) locate()
    }

    fun requestPermissions() {
        val needed = buildList {
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissions.launch(needed.toTypedArray())
    }

    LaunchedEffect(Unit) {
        if (LocationCell.hasPermission(context)) locate() else requestPermissions()
    }

    // The battery setting is changed in a system screen, so re-check when the user comes back.
    LifecycleResumeEffect(Unit) {
        batteryExempt = isIgnoringBatteryOptimisations(context)
        onPauseOrDispose { }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header(monitoring = monitoring, lossReported = lossReported)

        Section(title = "Your area") {
            Text(
                text = cell ?: if (locating) "Finding your area" else "Not set",
                fontFamily = FontFamily.Monospace,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "An area code about 1 km wide. Your exact location never leaves this phone.",
                color = Muted,
                fontSize = 13.sp,
            )
            TextButton(onClick = { if (LocationCell.hasPermission(context)) locate() else requestPermissions() }) {
                Text(if (cell == null) "Set my area" else "Update area")
            }
        }

        Button(
            onClick = {
                if (monitoring) PowerMonitorService.stop(context) else PowerMonitorService.start(context)
                monitoring = !monitoring
            },
            enabled = cell != null || monitoring,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(12.dp),
            colors = if (monitoring) {
                ButtonDefaults.buttonColors(containerColor = Surface, contentColor = Color.White)
            } else {
                ButtonDefaults.buttonColors()
            },
        ) {
            Text(if (monitoring) "Stop watching" else "Start watching for power cuts", fontSize = 16.sp)
        }

        if (!batteryExempt) {
            Section(title = "Keep running in the background") {
                Text(
                    "Some phones close background apps to save battery. Allow GridPulse to keep running so it can " +
                        "notice a power cut at night.",
                    color = Muted,
                    fontSize = 13.sp,
                )
                OutlinedButton(onClick = { requestBatteryExemption(context) }) { Text("Allow") }
            }
        }

        Section(title = "Demo mode") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Count any unplug as a power cut. Use this when presenting, because the venue Wi-Fi won't go down.",
                    color = Muted,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Switch(checked = demoMode, onCheckedChange = {
                    demoMode = it
                    prefs.demoMode = it
                })
            }
        }

        Section(title = "Server") {
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { prefs.serverUrl = serverUrl }) { Text("Save") }
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(prefs.serverUrl)))
                }) { Text("Open live map") }
            }
        }

        Section(title = "Activity") {
            if (activity.isEmpty()) {
                Text("Nothing yet.", color = Muted, fontSize = 13.sp)
            } else {
                activity.forEach { line ->
                    Text(line, fontSize = 13.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun Header(monitoring: Boolean, lossReported: Boolean) {
    val (label, color) = when {
        lossReported -> "Power cut reported" to Red
        monitoring -> "Watching for power cuts" to Green
        else -> "Not watching" to Muted
    }
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Text("GridPulse", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Box(Modifier.size(9.dp).background(color, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(label, color = color, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.uppercase(), color = Muted, fontSize = 11.sp, letterSpacing = 0.8.sp)
            content()
        }
    }
}

private fun isIgnoringBatteryOptimisations(context: android.content.Context): Boolean =
    context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true

@SuppressLint("BatteryLife")
private fun requestBatteryExemption(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    context.startActivity(intent)
}

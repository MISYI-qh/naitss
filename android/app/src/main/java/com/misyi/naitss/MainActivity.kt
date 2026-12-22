package com.misyi.naitss

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NaitssTheme { Home(tick) } }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }
}

@Composable
private fun NaitssTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Color(0xFF7C9CFF), onPrimary = Color(0xFF0F1115),
            background = Color(0xFF0F1115), onBackground = Color(0xFFE8EAF0),
            surface = Color(0xFF171A21), onSurface = Color(0xFFE8EAF0),
            surfaceVariant = Color(0xFF1E222B), onSurfaceVariant = Color(0xFF8A91A3),
            outline = Color(0xFF2A2F3A), error = Color(0xFFFF6B6B),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF3F5EEB), onPrimary = Color(0xFFFFFFFF),
            background = Color(0xFFF6F7FA), onBackground = Color(0xFF14161B),
            surface = Color(0xFFFFFFFF), onSurface = Color(0xFF14161B),
            surfaceVariant = Color(0xFFF3F4F7), onSurfaceVariant = Color(0xFF5B6270),
            outline = Color(0xFFE1E4EA), error = Color(0xFFD64545),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private fun accessibilityOn(ctx: Context): Boolean {
    val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val me = ComponentName(ctx, NaitssAccessibilityService::class.java).flattenToString()
    return enabled.split(':').any { it.equals(me, ignoreCase = true) }
}

private fun defaultModel(provider: String) = when (provider) {
    "anthropic" -> "claude-sonnet-5-5"
    "gemini" -> "gemini-2.0-flash"
    else -> "gpt-4o-mini"
}

@Composable
private fun Home(tick: Int) {
    val ctx = LocalContext.current
    var cfg by remember { mutableStateOf(runCatching { Prefs.get(ctx) }.getOrDefault(Config())) }
    var saved by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var micGranted by remember(tick) {
        mutableStateOf(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val a11yOn = remember(tick) { accessibilityOn(ctx) }
    val voice = remember { VoiceInput(ctx) }
    DisposableEffect(Unit) { onDispose { voice.stop() } }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        micGranted = it
    }

    val onMic: () -> Unit = {
        if (!micGranted) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (listening) {
            voice.stop()
            listening = false
        } else {
            listening = true
            message = null
            voice.start(
                onPartial = { task = it },
                onResult = {
                    task = it
                    listening = false
                },
                onError = {
                    message = it
                    listening = false
                },
            )
        }
    }
    val onSend: () -> Unit = {
        voice.stop()
        listening = false
        val err = AgentRunner.start(ctx.applicationContext, task)
        if (err != null) {
            message = err
        } else {
            message = null
            task = ""
            (ctx as? Activity)?.moveTaskToBack(true)
        }
    }
    val onSave: () -> Unit = {
        Prefs.save(ctx, cfg)
        saved = true
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
    ) {
        val wide = maxWidth >= 840.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = if (wide) 1040.dp else 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Header()
                val taskPanel: @Composable () -> Unit = {
                    TaskPanel(task, { task = it }, listening, message, onMic, onSend)
                }
                val setupPanel: @Composable () -> Unit = {
                    SetupPanel(
                        cfg = cfg,
                        onCfg = {
                            cfg = it
                            saved = false
                        },
                        a11yOn = a11yOn,
                        micOn = micGranted,
                        saved = saved,
                        onA11y = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onSave = onSave,
                    )
                }
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.weight(1f)) { taskPanel() }
                        Box(Modifier.weight(1f)) { setupPanel() }
                    }
                } else {
                    taskPanel()
                    setupPanel()
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF0F1115)),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(2) {
                    Box(
                        Modifier.size(width = 5.dp, height = 14.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF7C9CFF)),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Naitss", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Agen yang memakai HP seperti Anda",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun TaskPanel(
    task: String,
    onTask: (String) -> Unit,
    listening: Boolean,
    message: String?,
    onMic: () -> Unit,
    onSend: () -> Unit,
) {
    Panel("Perintah") {
        OutlinedTextField(
            value = task,
            onValueChange = onTask,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Tulis atau ucapkan perintah") },
            minLines = 3,
            shape = RoundedCornerShape(14.dp),
        )
        if (message != null) {
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMic) {
                Icon(
                    painterResource(R.drawable.ic_mic),
                    contentDescription = "Suara",
                    tint = if (listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSend, enabled = task.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
                Icon(painterResource(R.drawable.ic_send), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Jalankan")
            }
        }
        Text(
            "Aplikasi akan menyingkir ke belakang. Tombol muka Naitss tetap melayang; ketuk untuk menghentikan.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatusRow(ok: Boolean, text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(10.dp).clip(CircleShape)
                .background(if (ok) Color(0xFF5FD39A) else Color(0xFFFFB454)),
        )
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!ok && action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun SetupPanel(
    cfg: Config,
    onCfg: (Config) -> Unit,
    a11yOn: Boolean,
    micOn: Boolean,
    saved: Boolean,
    onA11y: () -> Unit,
    onMicPermission: () -> Unit,
    onSave: () -> Unit,
) {
    Panel("Pengaturan") {
        StatusRow(a11yOn, if (a11yOn) "Layanan aksesibilitas aktif" else "Layanan aksesibilitas belum aktif", "Aktifkan", onA11y)
        StatusRow(micOn, if (micOn) "Mikrofon diizinkan" else "Mikrofon belum diizinkan", "Izinkan", onMicPermission)
        StatusRow(
            cfg.apiKey.isNotBlank(),
            if (cfg.apiKey.isNotBlank()) "API key tersimpan" else "API key belum diisi",
            null,
            {},
        )

        Text("Penyedia AI", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("openai" to "OpenAI", "anthropic" to "Anthropic", "gemini" to "Gemini").forEach { (id, name) ->
                FilterChip(
                    selected = cfg.provider == id,
                    onClick = {
                        val model = if (cfg.model.isBlank() || cfg.model == defaultModel(cfg.provider)) {
                            defaultModel(id)
                        } else {
                            cfg.model
                        }
                        onCfg(cfg.copy(provider = id, model = model))
                    },
                    label = { Text(name) },
                )
            }
        }
        if (cfg.provider == "openai") {
            OutlinedTextField(
                value = cfg.baseUrl,
                onValueChange = { onCfg(cfg.copy(baseUrl = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Alamat dasar API") },
                supportingText = { Text("Juga untuk OpenRouter, DeepSeek, Kimi, Qwen, Groq") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
        }
        OutlinedTextField(
            value = cfg.model,
            onValueChange = { onCfg(cfg.copy(model = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        OutlinedTextField(
            value = cfg.apiKey,
            onValueChange = { onCfg(cfg.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API key") },
            supportingText = { Text("Disimpan terenkripsi di HP ini") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = RoundedCornerShape(14.dp),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (saved) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = Color(0xFF5FD39A),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Tersimpan", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave, shape = RoundedCornerShape(14.dp)) { Text("Simpan") }
        }
    }
}

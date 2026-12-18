package id.misyi.naitss.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.misyi.naitss.agent.NaitssAccessibilityService
import id.misyi.naitss.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class AppItem(val label: String, val pkg: String)

@Composable
fun AccessScreen(store: Store) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var a11y by remember { mutableStateOf(NaitssAccessibilityService.instance != null) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var contacts by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) }
    var allowed by remember { mutableStateOf(store.allowed) }
    var confirm by remember { mutableStateOf(store.confirmSensitive) }
    LaunchedEffect(Unit) {
        while (true) {
            a11y = NaitssAccessibilityService.instance != null
            overlay = Settings.canDrawOverlays(ctx)
            contacts = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
            delay(1000)
        }
    }
    val contactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contacts = it }
    val apps by produceState(emptyList<AppItem>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { AppItem(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
                .filter { it.pkg != ctx.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
        }
    }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Izin sistem", fontSize = 13.sp, color = cs.onSurfaceVariant) }
        item {
            PermRow("Layanan aksesibilitas", "Baca layar, ketuk, ketik, gulir", a11y, "Aktifkan") {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        item {
            PermRow("Tampil di atas aplikasi lain", "Agar Naitss bisa membuka app dari latar belakang", overlay, "Izinkan") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        item {
            PermRow("Kontak", "Mencari nomor untuk kirim pesan", contacts, "Izinkan") {
                contactLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface)
                    .border(1.dp, cs.outline, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Minta konfirmasi", fontWeight = FontWeight.Medium, color = cs.onSurface)
                    Text("Sebelum mengirim pesan atau mengetik", fontSize = 13.sp, color = cs.onSurfaceVariant)
                }
                AppSwitch(confirm) { confirm = it; store.confirmSensitive = it }
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            Text("Aplikasi yang boleh dikendalikan", fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        items(apps.size) { i ->
            val a = apps[i]
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, Modifier.weight(1f), color = cs.onBackground, fontSize = 15.sp)
                AppSwitch(a.pkg in allowed) { on ->
                    allowed = if (on) allowed + a.pkg else allowed - a.pkg
                    store.allowed = allowed
                }
            }
        }
    }
}

@Composable
private fun AppSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Switch(
        checked = on, onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = cs.primary, checkedThumbColor = cs.onPrimary,
            uncheckedTrackColor = cs.surfaceVariant, uncheckedThumbColor = cs.onSurfaceVariant, uncheckedBorderColor = cs.outline,
        ),
    )
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, action: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface)
            .border(1.dp, cs.outline, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, color = cs.onSurface)
            Text(sub, fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        if (ok) Text("Aktif", color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        else Text(action, color = cs.onPrimary, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(cs.primary).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

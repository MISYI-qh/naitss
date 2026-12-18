package id.misyi.naitss.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.misyi.naitss.data.Preset
import id.misyi.naitss.data.Provider
import id.misyi.naitss.data.Store
import id.misyi.naitss.data.presets
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelScreen(store: Store) {
    val cs = MaterialTheme.colorScheme
    var list by remember { mutableStateOf(store.providers()) }
    var active by remember { mutableStateOf(store.activeProvider()?.id ?: "") }
    var editing by remember { mutableStateOf<Provider?>(null) }

    fun persist(l: List<Provider>) { list = l; store.saveProviders(l) }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Penyedia aktif", fontSize = 13.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            if (list.isEmpty()) Text("Belum ada. Tambah dari daftar di bawah lalu isi API key.", color = cs.onSurfaceVariant, fontSize = 14.sp)
        }
        items(list.size) { i ->
            val p = list[i]
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface)
                    .border(1.dp, cs.outline, RoundedCornerShape(16.dp))
                    .clickable { active = p.id; store.activeId = p.id }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Radio(active == p.id)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.Medium, color = cs.onSurface)
                    Text(if (p.apiKey.isBlank()) "API key belum diisi" else p.model, fontSize = 13.sp, color = cs.onSurfaceVariant)
                }
                Text("Ubah", color = cs.primary, fontSize = 14.sp, modifier = Modifier.clickable { editing = p }.padding(8.dp))
            }
        }
        item {
            Spacer(Modifier.height(14.dp))
            Text("Tambah penyedia", fontSize = 13.sp, color = cs.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { pr ->
                    Text(
                        pr.name, fontSize = 14.sp, color = cs.onSurface,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, cs.outline, RoundedCornerShape(50))
                            .clickable { editing = newFrom(pr) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("API key disimpan terenkripsi di HP ini dan hanya dikirim ke penyedia yang kamu pilih.", fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
    }

    editing?.let { e ->
        val exists = list.any { it.id == e.id }
        var name by remember(e.id) { mutableStateOf(e.name) }
        var url by remember(e.id) { mutableStateOf(e.baseUrl) }
        var key by remember(e.id) { mutableStateOf(e.apiKey) }
        var model by remember(e.id) { mutableStateOf(e.model) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = cs.surface,
            title = { Text(if (exists) "Ubah penyedia" else "Penyedia baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    field("Nama", name) { name = it }
                    field("Base URL", url) { url = it }
                    field("API key", key, secret = true) { key = it }
                    field("Model", model) { model = it }
                }
            },
            confirmButton = {
                TextButton({
                    val np = e.copy(name = name.trim(), baseUrl = url.trim(), apiKey = key.trim(), model = model.trim())
                    persist(if (exists) list.map { if (it.id == e.id) np else it } else list + np)
                    if (active.isBlank() || !exists && list.size == 1) { active = np.id; store.activeId = np.id }
                    editing = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                Row {
                    if (exists) TextButton({
                        persist(list.filter { it.id != e.id })
                        if (active == e.id) { active = list.firstOrNull()?.id ?: ""; store.activeId = active }
                        editing = null
                    }) { Text("Hapus") }
                    TextButton({ editing = null }) { Text("Batal") }
                }
            },
        )
    }
}

private fun newFrom(p: Preset) = Provider(UUID.randomUUID().toString(), p.name, p.kind, p.baseUrl, "", p.model)

@Composable
private fun field(label: String, v: String, secret: Boolean = false, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = v, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary, unfocusedBorderColor = cs.outline,
            focusedTextColor = cs.onSurface, unfocusedTextColor = cs.onSurface,
        ),
    )
}

package id.misyi.naitss.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ChatScreen(vm: ChatVm) {
    val cs = MaterialTheme.colorScheme
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(vm.messages.size) {
        if (vm.messages.isNotEmpty()) list.animateScrollToItem(vm.messages.lastIndex)
    }
    Column(Modifier.fillMaxSize()) {
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = cs.primary, trackColor = cs.background)
        else Spacer(Modifier.height(2.dp))
        if (vm.messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Logo(64.dp)
                    Spacer(Modifier.height(18.dp))
                    Text("Mau dibantu apa?", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = cs.onBackground)
                    Spacer(Modifier.height(6.dp))
                    Text("Tulis perintah, Naitss yang jalanin.", fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = list,
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { items(vm.messages) { Bubble(it) } }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ketik perintah", color = cs.onSurfaceVariant) },
                shape = RoundedCornerShape(24.dp), maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary, unfocusedBorderColor = cs.outline,
                    focusedContainerColor = cs.surface, unfocusedContainerColor = cs.surface,
                    focusedTextColor = cs.onSurface, unfocusedTextColor = cs.onSurface, cursorColor = cs.primary,
                ),
            )
            Spacer(Modifier.width(8.dp))
            SendButton(enabled = input.isNotBlank() && !vm.busy) { vm.send(input.trim()); input = "" }
        }
    }
}

@Composable
private fun Bubble(m: UiMsg) {
    val cs = MaterialTheme.colorScheme
    when (m.role) {
        "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                m.text, color = cs.onSurface, fontSize = 15.sp, lineHeight = 22.sp,
                modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .background(cs.surfaceVariant).padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        "step" -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(2.dp).height(14.dp).background(cs.primary))
            Text(m.text, color = cs.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
        }
        else -> Text(m.text, color = cs.onBackground, fontSize = 15.sp, lineHeight = 23.sp, modifier = Modifier.fillMaxWidth())
    }
}

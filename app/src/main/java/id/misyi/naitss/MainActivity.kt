package id.misyi.naitss

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import id.misyi.naitss.ui.AccessScreen
import id.misyi.naitss.ui.ChatScreen
import id.misyi.naitss.ui.ChatVm
import id.misyi.naitss.ui.Logo
import id.misyi.naitss.ui.ModelScreen
import id.misyi.naitss.ui.NaitssTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NaitssTheme {
                val vm: ChatVm = viewModel()
                App(vm)
            }
        }
    }
}

@Composable
fun App(vm: ChatVm) {
    var tab by remember { mutableIntStateOf(0) }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(26.dp)
            Spacer(Modifier.width(10.dp))
            Text("Naitss", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = cs.onBackground)
            Spacer(Modifier.weight(1f))
            if (tab == 0 && vm.messages.isNotEmpty()) {
                Text("Baru", color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.clickable { vm.clear() }.padding(8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            listOf("Chat", "Model", "Akses").forEachIndexed { i, t ->
                Column(Modifier.weight(1f).clickable { tab = i }.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t, fontSize = 15.sp, fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (tab == i) cs.onBackground else cs.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (tab == i) cs.primary else cs.background))
                }
            }
        }
        HorizontalDivider(color = cs.outline)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> ChatScreen(vm)
                1 -> ModelScreen(vm.store)
                else -> AccessScreen(vm.store)
            }
        }
    }
    vm.pending?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.answer(false) },
            containerColor = cs.surface,
            title = { Text("Konfirmasi aksi") },
            text = { Text(p.text) },
            confirmButton = { TextButton({ vm.answer(true) }) { Text("Izinkan") } },
            dismissButton = { TextButton({ vm.answer(false) }) { Text("Tolak") } },
        )
    }
}

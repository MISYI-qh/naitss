package id.misyi.naitss.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.misyi.naitss.agent.Agent
import id.misyi.naitss.data.Msg
import id.misyi.naitss.data.Store
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

data class UiMsg(val role: String, val text: String)
class Pending(val text: String, val result: CompletableDeferred<Boolean>)

class ChatVm(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    val messages = mutableStateListOf<UiMsg>()
    var busy by mutableStateOf(false); private set
    var pending by mutableStateOf<Pending?>(null); private set
    private val history = mutableListOf<Msg>()

    private val agent = Agent(app, store) { text ->
        val d = CompletableDeferred<Boolean>()
        pending = Pending(text, d)
        val r = d.await()
        pending = null
        r
    }

    fun answer(ok: Boolean) { pending?.result?.complete(ok) }

    fun clear() { if (!busy) { messages.clear(); history.clear() } }

    fun send(text: String) {
        if (busy || text.isBlank()) return
        messages += UiMsg("user", text)
        history += Msg("user", text)
        busy = true
        viewModelScope.launch {
            val r = try {
                agent.run(history) { messages += UiMsg("step", it) }
            } catch (e: Exception) {
                history += Msg("assistant", "{\"final\":\"gagal\"}")
                "Error: ${e.message}"
            }
            messages += UiMsg("assistant", r)
            busy = false
        }
    }
}

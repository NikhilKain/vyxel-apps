package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.AdminCheckIn
import com.vythera.vyxelapps.BuildConfig
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.VYXEL_COMMUNITY_URL
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.i18n.LocalTr
import com.vythera.vyxelapps.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL


private class HelpTurn(val fromUser: Boolean, val text: String, val escalate: Boolean = false)

/**
 * The conversation, kept for as long as the process lives so leaving Help to try
 * a suggested step and coming back does not wipe it. Never written to disk.
 */
private object HelpSession {
    val turns = mutableStateListOf<HelpTurn>()
}

private sealed interface AskResult {
    data class Answer(val text: String, val escalate: Boolean) : AskResult
    data object RateLimited : AskResult
    data object Offline : AskResult
}

fun assistantAvailable(context: Context): Boolean =
    context.getString(R.string.assistant_endpoint).trim().startsWith("https://")

private suspend fun ask(context: Context, question: String, history: List<HelpTurn>, lang: String): AskResult =
    withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val endpoint = context.getString(R.string.assistant_endpoint).trim().trimEnd('/')
            val body = JSONObject()
                .put("question", question)
                // The check-in's hashed id: per-device rate limiting without a new identifier.
                .put("deviceId", AdminCheckIn.deviceId(context).take(32))
                .put("lang", lang)
                .put("appVersion", BuildConfig.VERSION_NAME)
                .put("history", JSONArray().apply {
                    history.takeLast(4).forEach { turn ->
                        put(JSONObject().put("role", if (turn.fromUser) "user" else "assistant").put("content", turn.text))
                    }
                })
            connection = (URL("$endpoint/v1/ask").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 45_000; doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            when (connection.responseCode) {
                200 -> {
                    val reply = JSONObject(connection.inputStream.bufferedReader().use { it.readText().take(65_536) })
                    AskResult.Answer(reply.optString("answer").trim(), reply.optBoolean("escalate"))
                }
                429 -> AskResult.RateLimited
                else -> AskResult.Offline
            }
        } catch (_: Exception) {
            AskResult.Offline
        } finally {
            connection?.disconnect()
        }
    }

/**
 * Help: a small assistant that answers from Vyxel's FAQ, with the community one tap
 * away. It handles the questions that have a known answer; anything else, and
 * anything it is unsure about, ends with a button to the community group.
 */
@Composable
fun HelpChatPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val turns = HelpSession.turns
    val tr = LocalTr.current
    val lang = tr.locale.language.ifBlank { "en" }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(turns.size, busy) { if (turns.isNotEmpty()) list.animateScrollToItem(turns.size + 1) }

    fun send() {
        val question = input.trim().take(600)
        if (question.isEmpty() || busy) return
        val history = turns.toList()
        turns += HelpTurn(true, question)
        input = ""
        busy = true
        scope.launch {
            turns += when (val result = ask(context, question, history, lang)) {
                is AskResult.Answer -> HelpTurn(false, result.text.ifBlank { tr("I'm not sure about that one. The community can help.") }, result.escalate)
                AskResult.RateLimited -> HelpTurn(false, tr("That's a lot of questions at once. Please wait a minute and try again."))
                AskResult.Offline -> HelpTurn(false, tr("Couldn't reach the assistant. Check your connection, or ask the community."), true)
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                StoreCard(Modifier.fillMaxWidth()) {
                    Eyebrow(t("HELP"))
                    Text(t("Ask about installing, updates, sources or themes. Answers come from Vyxel's help notes; for anything else, the community is there."),
                        style = MaterialTheme.typography.bodyMedium)
                    com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = { context.openUrl(VYXEL_COMMUNITY_URL) }) {
                        Icon(Sym.Forum, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(t("Ask the community"))
                    }
                    Text(t("Questions are answered by an AI model on Cloudflare and are not stored. Don't type passwords, licence keys or personal details."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(turns, key = { index, _ -> index }) { _, turn -> Bubble(turn) { context.openUrl(VYXEL_COMMUNITY_URL) } }
            if (busy) item(key = "busy") {
                Column(Modifier.fillMaxWidth(0.6f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("Thinking…"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(600) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(t("Ask a question")) },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                shape = RoundedCornerShape(24.dp),
            )
            FilledIconButton(onClick = { send() }, enabled = input.isNotBlank() && !busy) {
                Icon(Sym.Send, t("Send"))
            }
        }
    }
}

@Composable
private fun Bubble(turn: HelpTurn, onCommunity: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (turn.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (turn.fromUser) scheme.primaryContainer else scheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(turn.text, style = MaterialTheme.typography.bodyMedium,
                color = if (turn.fromUser) scheme.onPrimaryContainer else scheme.onSurface)
            if (turn.escalate) com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = onCommunity) {
                Icon(Sym.Forum, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(t("Ask the community"))
            }
        }
    }
}

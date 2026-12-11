package im.kaiye.vocalab.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import im.kaiye.vocalab.data.audio.AudioRecorderManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ReadingLibrary(store: ReadingStore, getFeedback: suspend (ByteArray, Reading) -> String, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var readings by remember { mutableStateOf(store.list()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val reading = readings.find { it.id == selected }
    var paste by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var feedbackJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    val recorder = remember { AudioRecorderManager(60.0) }
    DisposableEffect(recorder) { onDispose { recorder.cancelRecording() } }
    var revision by remember { mutableIntStateOf(0) }
    val wav = remember(selected, revision) { reading?.let { runCatching { store.audio(it.id).readFully() }.getOrNull() } }
    val feedback = remember(selected, revision) { if (reading != null && wav != null) store.feedback(reading.id, wav) else "" }
    var hints by remember(selected) { mutableStateOf(false) }
    fun work(action: suspend () -> Unit): kotlinx.coroutines.Job? {
        if (busy) return null
        busy = true
        error = ""
        return scope.launch {
            try { action() } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.localizedMessage ?: "操作失败，可重试" }
            finally { busy = false; feedbackJob = null }
        }
    }
    fun importRaw(raw: String) {
        val saved = store.save(raw)
        readings = store.list()
        selected = saved.id
        paste = false
        draft = ""
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            val raw = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val buffer = CharArray(8192)
                    val result = StringBuilder()
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        require(result.length + count <= 1_000_000) { "练习包过大" }
                        result.append(buffer, 0, count)
                    }
                    result.toString()
                } ?: error("文件无法打开")
            }
            importRaw(raw)
        }
    }
    fun finish() {
        val item = reading ?: return
        if (!active) return
        active = false
        work {
            val audio = recorder.stopRecording() ?: error("录音太短，请再试一次")
            store.keepAudio(item.id, audio.wavBytes)
            revision++
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            error = ""
            active = recorder.startRecording(scope, onMaxDurationReached = { finish() }, onError = { active = false; error = it })
        } else error = "可以继续阅读，录音需要麦克风权限"
    }
    fun back() {
        if (busy || active) return
        error = ""
        if (paste) paste = false else if (selected != null) selected = null else close()
    }
    var provider by remember(store) { mutableStateOf(store.selectedProvider()) }
    var configure by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { back() }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(reading?.title ?: "拾句 · 阅读材料", style = MaterialTheme.typography.titleLarge)
                if (reading != null) {
                    Text(reading.source.ifBlank { "本地材料" })
                    Text(reading.article)
                    Text(reading.question, style = MaterialTheme.typography.titleMedium)
                    if (reading.hint.isNotBlank() || reading.reference.isNotBlank()) {
                        TextButton(onClick = { hints = !hints }) { Text(if (hints) "收起提示" else "看看提示 / 参考句") }
                        if (hints) Text(listOf(reading.hint, reading.reference).filter { it.isNotBlank() }.joinToString("\n"))
                    }
                    TextButton(enabled = !active && !busy, onClick = { configure = true }) { Text("复述服务 · ${provider.label}") }
                    Text(provider.disclosure)
                    if (feedback.isNotBlank()) Text(feedback)
                    val seconds by recorder.durationSeconds.collectAsState()
                    Button(enabled = !busy, onClick = {
                        if (active) finish() else permission.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Text(if (active) "结束并保存 · ${seconds.toInt()} 秒" else if (wav == null) "讲一遍 · 30–60 秒" else "同题再讲一次") }
                    if (wav != null && !active) {
                        Text("本次录音已保存在本机")
                        Button(enabled = !busy, onClick = { feedbackJob = work {
                            val result = getFeedback(wav, reading)
                            store.keepFeedback(reading.id, wav, result)
                            revision++
                        } }) { Text(if (busy) "处理中…" else "用当前录音获取反馈") }
                        if (busy && provider == ReadingProvider.META && feedbackJob != null) {
                            TextButton(onClick = { feedbackJob?.cancel() }) { Text("取消等待，保留录音") }
                        }
                    }
                } else if (paste) {
                    OutlinedTextField(draft, { draft = it }, label = { Text("shiju-lesson-v1 JSON") }, maxLines = 6)
                    Button(enabled = !busy, onClick = { work { importRaw(draft) } }) { Text("保存材料") }
                } else {
                    TextButton(onClick = { paste = true }) { Text("粘贴练习包") }
                    TextButton(onClick = { picker.launch(arrayOf("application/json", "text/plain")) }) { Text("选择本地文件") }
                    readings.forEach { item -> OutlinedButton(onClick = { selected = item.id; error = "" }) { Text(item.title) } }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(enabled = !busy && !active, onClick = { back() }) { Text(if (reading != null) "返回材料库" else "返回") }
            }
        }
    }
    if (configure) ReadingProviderSettings(store, provider, onSave = { profile ->
        try {
            store.select(profile)
            provider = profile.provider
            configure = false
        } catch (e: Exception) { configure = false; error = "设置保存失败" }
    }, close = { configure = false })
}
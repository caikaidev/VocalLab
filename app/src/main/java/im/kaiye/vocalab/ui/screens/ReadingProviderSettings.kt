package im.kaiye.vocalab.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ReadingProviderSettings(store: ReadingStore, initial: ReadingProvider, onSave: (ReadingProfile) -> Unit, close: () -> Unit) {
    var provider by remember { mutableStateOf(initial) }
    val saved = remember(provider) { store.profile(provider) }
    var secret by remember(provider) { mutableStateOf(saved.key) }
    var model by remember(provider) { mutableStateOf(saved.model) }
    var message by remember(provider) { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val client = remember { ReadingProviderClient() }
    val profile = ReadingProfile(provider, secret.trim(), model.trim())
    val valid = provider == ReadingProvider.GEMINI || (profile.key.isNotBlank() && profile.model.isNotBlank())
    AlertDialog(onDismissRequest = close, title = { Text("复述反馈服务") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ReadingProvider.entries.forEach { item ->
                TextButton(enabled = !testing, onClick = { provider = item }) {
                    Text((if (provider == item) "✓ " else "") + item.label)
                }
            }
            Text(provider.disclosure)
            if (provider != ReadingProvider.GEMINI) {
                OutlinedTextField(secret, { secret = it; message = "" }, enabled = !testing,
                    modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    label = { Text("${provider.label} Key") })
                OutlinedTextField(model, { model = it; message = "" }, enabled = !testing, singleLine = true,
                    label = { Text("反馈模型") })
                TextButton(enabled = valid && !testing, onClick = {
                    testing = true
                    scope.launch {
                        try {
                            client.checkModel(profile)
                            message = "模型列表可访问并包含所选模型；录音反馈尚未验证"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { message = e.localizedMessage ?: "模型列表访问失败" }
                        finally { testing = false }
                    }
                }) { Text(if (testing) "检查中…" else "检查模型列表") }
                Text("点获取反馈时才使用该供应商的付费接口。费用以供应商账单为准，未计入应用用量估算。")
            } else {
                Text("Key、模型和中转沿用设置页的 TEXT 配置。仅填中转的探活不能验证复述反馈。")
            }
            if (message.isNotBlank()) Text(message)
        }
    }, confirmButton = { TextButton(enabled = valid && !testing, onClick = { onSave(profile) }) { Text("保存选择") } },
        dismissButton = { TextButton(onClick = close) { Text("取消") } })
}

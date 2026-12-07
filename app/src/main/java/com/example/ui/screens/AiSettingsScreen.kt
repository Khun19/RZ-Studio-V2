package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.privacy.GeminiApiConnectionTester
import com.example.privacy.GeminiApiKeyStore
import com.example.ui.i18n.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AiMode(val storageValue: String) { AUTO("auto"), CLOUD("cloud"), LOCAL("local") }

@Composable
fun AiSettingsScreen(language: AppLanguage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isMy = language == AppLanguage.BURMESE
    val store = remember { GeminiApiKeyStore(context) }
    val prefs = remember { context.getSharedPreferences("rz_ai_settings", 0) }
    var apiKey by remember { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf(prefs.getString("model", "gemini-4-carbon") ?: "gemini-4-carbon") }
    var hasSavedKey by remember { mutableStateOf(store.hasKey()) }
    var mode by remember {
        mutableStateOf(AiMode.entries.firstOrNull { it.storageValue == prefs.getString("mode", "auto") } ?: AiMode.AUTO)
    }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (isMy) "AI ဆက်တင်များ" else "AI Settings", style = MaterialTheme.typography.headlineSmall)
        Text(if (isMy) "Cloud AI နှင့် ဖုန်းတွင်း Local Processing ကို ရွေးချယ်ပါ။"
            else "Choose between optional cloud AI and on-device processing.")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                AiMode.entries.forEach { option ->
                    Row {
                        RadioButton(selected = mode == option, onClick = {
                            mode = option
                            prefs.edit().putString("mode", option.storageValue).apply()
                        })
                        Text(when (option) {
                            AiMode.AUTO -> if (isMy) "Auto — အလိုအလျောက်" else "Auto"
                            AiMode.CLOUD -> if (isMy) "Cloud AI — အင်တာနက်ဖြင့်" else "Cloud AI"
                            AiMode.LOCAL -> if (isMy) "Local Only — ဖုန်းတွင်းသာ" else "Local Only"
                        }, modifier = Modifier.padding(top = 14.dp))
                    }
                }
            }
        }
        Text("Google Gemini API", style = MaterialTheme.typography.titleMedium)
        Text(if (isMy) "API Key ကို ထည့်ပြီး Save လုပ်ပါ။ Android Keystore ဖြင့် encrypt လုပ်သိမ်းမည်။"
            else "Add your API key. It is encrypted with an Android Keystore key before being saved.")
        OutlinedTextField(value = apiKey, onValueChange = { apiKey = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Gemini API Key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(value = model, onValueChange = { model = it; prefs.edit().putString("model", it.trim()).apply() },
            modifier = Modifier.fillMaxWidth(), label = { Text(if (isMy) "Model အမည်" else "Model name") },
            singleLine = true)
        Text(if (hasSavedKey) {
            if (isMy) "API Key သိမ်းဆည်းထားသည်။" else "An encrypted API key is saved on this device."
        } else if (isMy) "API Key မသိမ်းဆည်းရသေးပါ။" else "No API key saved.",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = {
            runCatching {
                store.save(apiKey)
                prefs.edit().putString("model", model.trim()).apply()
            }.onSuccess {
                hasSavedKey = true
                apiKey = ""
                status = if (isMy) "API Key ကို လုံခြုံစွာ သိမ်းဆည်းပြီးပါပြီ။" else "API key saved on this device."
            }.onFailure { status = it.message ?: "Unable to save API key." }
        }, enabled = apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (isMy) "API Key သိမ်းမည်" else "Save API Key")
        }
        OutlinedButton(onClick = {
            testing = true
            status = null
            scope.launch {
                val key = runCatching { store.read() }.getOrNull() ?: apiKey.takeIf { it.isNotBlank() }
                val result = if (key.isNullOrBlank()) Result.failure(IllegalStateException("Save or enter an API key first."))
                    else withContext(Dispatchers.IO) { GeminiApiConnectionTester.test(key, model.trim()) }
                testing = false
                status = result.fold({ it }, { it.message ?: "API test failed." })
            }
        }, enabled = !testing && (hasSavedKey || apiKey.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
            Text(if (testing) "Testing…" else if (isMy) "API ချိတ်ဆက်မှု စမ်းသပ်ရန်" else "Test API Connection")
        }
        if (hasSavedKey) TextButton(onClick = { confirmRemove = true }) {
            Text(if (isMy) "API Key ဖျက်ရန်" else "Remove API Key")
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(4.dp))
        Text(if (isMy)
            "သတိပြုရန် — စမ်းသပ်မှုသည် Google သို့ test prompt ပို့မည်။ API quota/ကုန်ကျစရိတ် ရှိနိုင်သည်။ Client app တွင် အသုံးပြုသော key ကို server-side secret အဖြစ် မယူဆရပါ။"
            else "Note: Testing sends a short prompt to Google. API usage may incur quota limits or charges. A key used by a client app is not a server-side secret; use a controlled backend for stronger production protection.",
            style = MaterialTheme.typography.bodySmall)
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(if (isMy) "API Key ဖျက်မလား?" else "Remove API key?") },
        text = { Text(if (isMy) "သိမ်းထားသော key နှင့် encryption key ကို ဖျက်မည်။" else "The saved key and encryption key will be deleted.") },
        confirmButton = { TextButton(onClick = {
            store.clear()
            hasSavedKey = false
            apiKey = ""
            status = if (isMy) "API Key ဖျက်ပြီးပါပြီ။" else "API key removed."
            confirmRemove = false
        }) { Text(if (isMy) "ဖျက်မည်" else "Remove") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) {
            Text(if (isMy) "မလုပ်တော့ပါ" else "Cancel")
        } }
    )
}

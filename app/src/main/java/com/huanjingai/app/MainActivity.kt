package com.huanjingai.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class ChatMessage(val role: String, val content: String)
private data class CharacterCard(val name: String, val prompt: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HuanJingApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HuanJingApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("huanjingai", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var baseUrl by remember { mutableStateOf(prefs.getString("baseUrl", "https://api.openai.com/v1") ?: "") }
    var apiKey by remember { mutableStateOf(prefs.getString("apiKey", "") ?: "") }
    var model by remember { mutableStateOf(prefs.getString("model", "gpt-4o-mini") ?: "") }
    var characters by remember { mutableStateOf(loadCharacters(prefs)) }
    var selected by remember { mutableIntStateOf(0) }
    var messages by remember { mutableStateOf(loadMessages(prefs)) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("请在设置中填写可用的 AI 接口") }
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newPrompt by remember { mutableStateOf("") }

    fun persistMessages() {
        val array = JSONArray()
        messages.forEach { array.put(JSONObject().put("role", it.role).put("content", it.content)) }
        prefs.edit().putString("messages", array.toString()).apply()
    }

    fun send() {
        val question = draft.trim()
        if (question.isEmpty() || busy) return
        if (apiKey.isBlank()) {
            tab = 2
            status = "请先填写 API Key"
            return
        }
        val conversation = messages + ChatMessage("user", question)
        messages = conversation
        draft = ""
        persistMessages()
        busy = true
        status = "正在连接 AI…"
        val prompt = characters.getOrNull(selected)?.prompt ?: "你是一个有帮助的 AI 助手。"
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    requestAI(baseUrl, apiKey, model, prompt, conversation)
                }
                messages = messages + ChatMessage("assistant", answer)
                persistMessages()
                status = "回复完成"
            } catch (e: Exception) {
                status = "请求失败：" + (e.message ?: "未知错误")
            } finally {
                busy = false
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFB69CFF),
        secondary = Color(0xFF8ED8D0),
        background = Color(0xFF101018),
        surface = Color(0xFF202030)
    )) {
        Scaffold(
            containerColor = Color(0xFF101018),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("幻境AI", fontWeight = FontWeight.Bold)
                            Text("让每个想象都有回应", fontSize = 11.sp, color = Color.LightGray)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF191925),
                        titleContentColor = Color.White
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF191925)) {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Text("聊") }, label = { Text("对话") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Text("人") }, label = { Text("角色") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Text("设") }, label = { Text("设置") })
                }
            }
        ) { padding ->
            when (tab) {
                0 -> Column(Modifier.fillMaxSize().padding(padding).padding(12.dp)) {
                    Row {
                        Text("当前角色：", color = Color.LightGray)
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { expanded = true }) {
                                Text(characters.getOrNull(selected)?.name ?: "默认助手")
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                characters.forEachIndexed { index, character ->
                                    DropdownMenuItem(
                                        text = { Text(character.name) },
                                        onClick = { selected = index; expanded = false }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            messages = emptyList()
                            persistMessages()
                            status = "对话已清空"
                        }) { Text("清空") }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        if (messages.isEmpty()) {
                            item {
                                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))) {
                                    Column(Modifier.padding(18.dp)) {
                                        Text("欢迎来到幻境", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                        Text("选择角色，开始一段新的对话。", color = Color.LightGray)
                                    }
                                }
                            }
                        }
                        items(messages) { message ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (message.role == "user") Color(0xFF514078) else Color(0xFF252535)
                                )
                            ) {
                                Text(
                                    message.content,
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    color = Color.White
                                )
                            }
                        }
                    }
                    Text(status, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(vertical = 5.dp))
                    Row {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("输入消息…") },
                            maxLines = 4
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { send() }, enabled = !busy && draft.isNotBlank()) {
                            Text(if (busy) "…" else "发送")
                        }
                    }
                }
                1 -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Row {
                        Text("我的角色", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { showCreate = true }) { Text("＋ 创建") }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(characters) { character ->
                            Card(
                                onClick = {
                                    selected = characters.indexOf(character)
                                    tab = 0
                                },
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))
                            ) {
                                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                    Text(character.name, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text(character.prompt, color = Color.LightGray, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (showCreate) {
                        AlertDialog(
                            onDismissRequest = { showCreate = false },
                            title = { Text("创建角色") },
                            text = {
                                Column {
                                    OutlinedTextField(newName, { newName = it }, label = { Text("角色名称") })
                                    OutlinedTextField(newPrompt, { newPrompt = it }, label = { Text("角色设定") }, minLines = 3)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    if (newName.isNotBlank() && newPrompt.isNotBlank()) {
                                        characters = characters + CharacterCard(newName.trim(), newPrompt.trim())
                                        saveCharacters(prefs, characters)
                                        newName = ""
                                        newPrompt = ""
                                        showCreate = false
                                    }
                                }) { Text("保存") }
                            },
                            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("取消") } }
                        )
                    }
                }
                else -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("AI 接口设置", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "填写 AI 服务商提供的 OpenAI 兼容接口信息。没有有效的 API Key 和模型，无法调用云端 AI。",
                        color = Color.LightGray,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(baseUrl, { baseUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Base URL") }, singleLine = true)
                    OutlinedTextField(apiKey, { apiKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API Key") }, singleLine = true)
                    OutlinedTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), label = { Text("模型名称") }, singleLine = true)
                    Button(
                        onClick = {
                            prefs.edit().putString("baseUrl", baseUrl.trim().trimEnd('/'))
                                .putString("apiKey", apiKey.trim())
                                .putString("model", model.trim()).apply()
                            status = "设置已保存在本机"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("保存设置") }
                    Text("注意：首版将 API Key 保存在本机应用配置中，请勿分享设备或应用数据。", color = Color.Gray, fontSize = 12.sp)
                    Text("幻境AI 0.1.0", color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun requestAI(
    baseUrl: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    history: List<ChatMessage>
): String {
    val endpoint = baseUrl.trim().trimEnd('/') + "/chat/completions"
    val messages = JSONArray()
    messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
    history.forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
    val body = JSONObject().put("model", model).put("messages", messages)
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 60000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Authorization", "Bearer $apiKey")
    }
    try {
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("HTTP $code: " + response.take(300))
        return JSONObject(response).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
    } finally {
        connection.disconnect()
    }
}

private fun loadCharacters(prefs: android.content.SharedPreferences): List<CharacterCard> {
    return try {
        val raw = prefs.getString("characters", null)
        if (raw == null) return listOf(CharacterCard("默认助手", "你是一个有帮助、诚实、清晰的 AI 助手。"))
        val array = JSONArray(raw)
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            CharacterCard(item.getString("name"), item.getString("prompt"))
        }.ifEmpty { listOf(CharacterCard("默认助手", "你是一个有帮助的 AI 助手。")) }
    } catch (_: Exception) {
        listOf(CharacterCard("默认助手", "你是一个有帮助、诚实、清晰的 AI 助手。"))
    }
}

private fun saveCharacters(prefs: android.content.SharedPreferences, characters: List<CharacterCard>) {
    val array = JSONArray()
    characters.forEach { array.put(JSONObject().put("name", it.name).put("prompt", it.prompt)) }
    prefs.edit().putString("characters", array.toString()).apply()
}

private fun loadMessages(prefs: android.content.SharedPreferences): List<ChatMessage> {
    return try {
        val array = JSONArray(prefs.getString("messages", "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            ChatMessage(item.getString("role"), item.getString("content"))
        }
    } catch (_: Exception) {
        emptyList()
    }
}

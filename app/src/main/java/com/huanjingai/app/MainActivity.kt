package com.huanjingai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import java.util.UUID
import java.io.File
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private data class ChatMessage(val role: String, val content: String)
private data class CharacterCard(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMessage: String = "",
    val exampleDialogue: String = "",
    val systemPrompt: String = "",
    val creatorNotes: String = "",
    val tags: List<String> = emptyList(),
    val longMemory: String = "",
    val speechStyle: String = "",
    val relationship: String = "",
    val characterGoal: String = "",
    val postHistoryInstructions: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val avatarUri: String = "",
    val coverUri: String = ""
)
private data class WorldEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val keys: List<String>,
    val content: String,
    val enabled: Boolean = true,
    val matchMode: String = "包含",
    val caseSensitive: Boolean = false,
    val priority: Int = 0,
    val maxChars: Int = 1800
)
private data class WorldRecord(
    val id: String = UUID.randomUUID().toString(),
    val category: String,
    val name: String,
    val summary: String = "",
    val details: String = "",
    val tags: List<String> = emptyList()
)
private data class WorldProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val genre: String = "",
    val premise: String = "",
    val rules: String = "",
    val locations: String = "",
    val factions: String = "",
    val timeline: String = "",
    val notes: String = "",
    val characters: String = "",
    val species: String = "",
    val creatures: String = "",
    val artifacts: String = "",
    val economy: String = "",
    val taboos: String = "",
    val records: List<WorldRecord> = emptyList()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HuanJingApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HuanJingApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("huanjingai", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var chatWallpaperUri by remember { mutableStateOf(prefs.getString("chat_wallpaper_uri", null)) }
    var wallpaperOpacity by remember { mutableFloatStateOf(prefs.getFloat("chat_wallpaper_opacity", 0.34f)) }
    val wallpaperBitmap by produceState<Bitmap?>(initialValue = null, key1 = chatWallpaperUri) {
        value = if (chatWallpaperUri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            decodeSampledBitmap(context, Uri.parse(chatWallpaperUri), 1440, 2560)
        }
    }
    var primaryBaseUrl by remember { mutableStateOf(prefs.getString("primaryBaseUrl", prefs.getString("baseUrl", "https://api.openai.com/v1")) ?: "") }
    var primaryApiKey by remember { mutableStateOf(prefs.getString("primaryApiKey", prefs.getString("apiKey", "")) ?: "") }
    var primaryModel by remember { mutableStateOf(prefs.getString("primaryModel", prefs.getString("model", "gpt-4o-mini")) ?: "") }
    var backupBaseUrl by remember { mutableStateOf(prefs.getString("backupBaseUrl", "https://api.openai.com/v1") ?: "") }
    var backupApiKey by remember { mutableStateOf(prefs.getString("backupApiKey", "") ?: "") }
    var backupModel by remember { mutableStateOf(prefs.getString("backupModel", "gpt-4o-mini") ?: "") }
    var activeModelSlot by remember { mutableIntStateOf(prefs.getInt("activeModelSlot", 1).coerceIn(1, 2)) }
    var temperatureText by remember { mutableStateOf(prefs.getFloat("temperature", 0.9f).toString()) }
    var topPText by remember { mutableStateOf(prefs.getFloat("topP", 1.0f).toString()) }
    var maxTokensText by remember { mutableStateOf(prefs.getInt("maxTokens", 1200).toString()) }
    var contextLimitText by remember { mutableStateOf(prefs.getInt("contextLimit", 24).toString()) }
    var autoMemoryEnabled by remember { mutableStateOf(prefs.getBoolean("autoMemoryEnabled", true)) }
    var threadMemories by remember { mutableStateOf(loadStringMap(prefs, "thread_memories")) }
    var memorySummaryCounts by remember { mutableStateOf(loadStringMap(prefs, "memory_summary_counts")) }
    val activeBaseUrl = if (activeModelSlot == 1) primaryBaseUrl else backupBaseUrl
    val activeApiKey = if (activeModelSlot == 1) primaryApiKey else backupApiKey
    val activeModel = if (activeModelSlot == 1) primaryModel else backupModel
    var characters by remember {
        mutableStateOf(run {
            val loaded = loadCharacters(prefs)
            if (prefs.getBoolean("seed_linger_added", false)) loaded
            else (loaded + createLingerCharacter()).also {
                prefs.edit().putString("characters_v2", charactersToJson(it).toString())
                    .putBoolean("seed_linger_added", true).apply()
            }
        })
    }
    var selectedId by remember { mutableStateOf(characters.firstOrNull { it.name == "灵儿" }?.id ?: characters.first().id) }
    var sessions by remember { mutableStateOf<Map<String, List<ChatMessage>>>(loadSessions(prefs, characters).let { loaded -> loaded + characters.filter { it.id !in loaded }.associate { it.id to emptyList<ChatMessage>() } }) }
    var sessionOwners by remember { mutableStateOf<Map<String, String>>(loadStringMap(prefs, "session_owners") + characters.associate { it.id to it.id }) }
    var sessionTitles by remember { mutableStateOf<Map<String, String>>(loadStringMap(prefs, "session_titles")) }
    var activeSessions by remember { mutableStateOf<Map<String, String>>(loadStringMap(prefs, "active_sessions")) }
    var entries by remember { mutableStateOf(loadWorldBook(prefs)) }
    var worlds by remember { mutableStateOf(loadWorldProjects(prefs)) }
    var selectedWorldId by remember { mutableStateOf(prefs.getString("selected_world_id", "") ?: "") }
    var threadWorldSelections by remember {
        val savedSelections = loadStringMap(prefs, "thread_world_selections")
        mutableStateOf(sessions.keys.associateWith { threadId -> savedSelections[threadId] ?: selectedWorldId })
    }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("请在设置中填写可用的 AI 接口") }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                chatWallpaperUri = uri.toString()
                prefs.edit().putString("chat_wallpaper_uri", chatWallpaperUri).apply()
                status = "聊天背景已更新"
            } catch (e: Exception) { status = "背景图片读取失败：" + (e.message ?: "权限不足") }
        }
    }
    var showCharacterEditor by remember { mutableStateOf(false) }
    var editingCharacter by remember { mutableStateOf<CharacterCard?>(null) }
    var showWorldEditor by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<WorldEntry?>(null) }
    var showWorldProjectEditor by remember { mutableStateOf(false) }
    var editingWorldProject by remember { mutableStateOf<WorldProject?>(null) }
    var managingWorldId by remember { mutableStateOf<String?>(null) }
    var editingWorldRecord by remember { mutableStateOf<WorldRecord?>(null) }
    var showWorldRecordEditor by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf("") }
    var pendingChatExport by remember { mutableStateOf("") }
    var pendingBackupFile by remember { mutableStateOf<File?>(null) }
    var showThreadMemoryDialog by remember { mutableStateOf(false) }
    var threadMemoryDraft by remember { mutableStateOf("") }
    var interactionModes by remember { mutableStateOf(loadStringMap(prefs, "thread_interaction_modes")) }
    var sceneNotes by remember { mutableStateOf(loadStringMap(prefs, "thread_scene_notes")) }

    val selectedCharacter = characters.firstOrNull { it.id == selectedId } ?: characters.first()
    val characterThreads = sessions.keys.filter { sessionOwners[it] == selectedCharacter.id }
    val activeThreadId = activeSessions[selectedCharacter.id]?.takeIf { it in characterThreads }
        ?: characterThreads.firstOrNull() ?: selectedCharacter.id
    val activeThreadWorldId = threadWorldSelections[activeThreadId] ?: selectedWorldId
    val selectedWorld = worlds.firstOrNull { it.id == activeThreadWorldId }
    val messages = sessions[activeThreadId] ?: emptyList()
    val activeInteractionMode = interactionModes[activeThreadId] ?: "沉浸角色扮演"
    var sceneDraft by remember(activeThreadId) { mutableStateOf(sceneNotes[activeThreadId].orEmpty()) }

    fun persistThreadMetadata() {
        prefs.edit().putString("session_owners", JSONObject(sessionOwners).toString())
            .putString("session_titles", JSONObject(sessionTitles).toString())
            .putString("active_sessions", JSONObject(activeSessions).toString()).apply()
    }

    fun saveSessions(next: Map<String, List<ChatMessage>>) {
        sessions = next
        prefs.edit().putString("sessions", sessionsToJson(next).toString()).apply()
    }
    fun saveCharacters(next: List<CharacterCard>) {
        val existingIds = characters.map { it.id }.toSet()
        val addedCards = next.filterNot { it.id in existingIds }
        characters = next
        prefs.edit().putString("characters_v2", charactersToJson(next).toString()).apply()
        if (addedCards.isNotEmpty()) {
            sessions = sessions + addedCards.associate { it.id to emptyList<ChatMessage>() }
            sessionOwners = sessionOwners + addedCards.associate { it.id to it.id }
            activeSessions = activeSessions + addedCards.associate { it.id to it.id }
            threadWorldSelections = threadWorldSelections + addedCards.associate { it.id to "" }
            prefs.edit().putString("sessions", sessionsToJson(sessions).toString())
                .putString("thread_world_selections", JSONObject(threadWorldSelections).toString()).apply()
            persistThreadMetadata()
        }
        if (next.none { it.id == selectedId }) selectedId = next.first().id
    }
    fun saveEntries(next: List<WorldEntry>) {
        entries = next
        prefs.edit().putString("world_book", worldBookToJson(next).toString()).apply()
    }
    fun saveThreadMemory(threadId: String, memory: String, messageCount: Int) {
        threadMemories = threadMemories + (threadId to memory)
        memorySummaryCounts = memorySummaryCounts + (threadId to messageCount.toString())
        prefs.edit().putString("thread_memories", JSONObject(threadMemories).toString())
            .putString("memory_summary_counts", JSONObject(memorySummaryCounts).toString()).apply()
    }

    fun clearThreadMemory(threadId: String) {
        threadMemories = threadMemories - threadId
        memorySummaryCounts = memorySummaryCounts - threadId
        prefs.edit().putString("thread_memories", JSONObject(threadMemories).toString())
            .putString("memory_summary_counts", JSONObject(memorySummaryCounts).toString()).apply()
    }

    fun setActiveThreadWorld(worldId: String) {
        threadWorldSelections = threadWorldSelections + (activeThreadId to worldId)
        selectedWorldId = worldId
        prefs.edit().putString("thread_world_selections", JSONObject(threadWorldSelections).toString())
            .putString("selected_world_id", selectedWorldId).apply()
    }

    fun saveWorldProjects(next: List<WorldProject>) {
        worlds = next
        val validWorldIds = next.map { it.id }.toSet()
        threadWorldSelections = threadWorldSelections.mapValues { (_, id) -> if (id in validWorldIds) id else "" }
        if (selectedWorldId !in validWorldIds) selectedWorldId = next.firstOrNull()?.id ?: ""
        prefs.edit().putString("world_projects", worldProjectsToJson(next).toString())
            .putString("thread_world_selections", JSONObject(threadWorldSelections).toString())
            .putString("selected_world_id", selectedWorldId).apply()
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("无法读取文件")
                val bundle = parseCharacterBundle(raw)
                val imported = bundle.first
                val updated = characters.filterNot { it.name == imported.name } + imported
                saveCharacters(updated)
                if (bundle.second.isNotEmpty()) saveEntries(entries + bundle.second)
                selectedId = imported.id
                status = "角色卡已导入：${imported.name}（世界书 ${bundle.second.size} 条）"
                tab = 1
            } catch (e: Exception) {
                status = "导入失败：${e.message ?: "文件格式不正确"}"
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(pendingExport) }
                    ?: error("无法写入文件")
                status = "角色卡 JSON 已导出"
            } catch (e: Exception) {
                status = "导出失败：${e.message ?: "写入失败"}"
            }
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) {
            try {
                val source = pendingBackupFile ?: error("备份文件尚未生成")
                context.contentResolver.openOutputStream(uri)?.use { output -> source.inputStream().use { it.copyTo(output) } }
                    ?: error("无法写入备份文件")
                status = "完整备份已导出，包含可读取的图片资源（未包含 API Key）"
                source.delete()
                pendingBackupFile = null
            } catch (e: Exception) {
                status = "备份导出失败：" + (e.message ?: "写入失败")
            }
        }
    }

    val chatExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(pendingChatExport) }
                    ?: error("无法写入文件")
                status = "当前剧情线已导出为 TXT"
            } catch (e: Exception) {
                status = "对话导出失败：" + (e.message ?: "写入失败")
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                val root = readHuanjingBackup(context, uri)
                require(root.optString("format") == "huanjingai_backup") { "这不是幻境AI完整备份文件" }
                require(root.optInt("schema_version", 0) in 1..2) { "暂不支持此备份版本" }
                val data = root.getJSONObject("data")
                val importedCharacters = parseCharacterArray(data.getJSONArray("characters"))
                require(importedCharacters.isNotEmpty()) { "备份中没有角色卡" }
                val importedSessions = data.getJSONObject("sessions")
                val importedEntries = data.getJSONArray("world_book")
                val importedWorlds = data.getJSONArray("world_projects")
                val importedThreadWorldSelections = data.optJSONObject("thread_world_selections") ?: JSONObject().apply {
                    val threadIds = importedSessions.keys()
                    val legacyWorldId = data.optString("selected_world_id")
                    while (threadIds.hasNext()) put(threadIds.next(), legacyWorldId)
                }
                val editor = prefs.edit()
                    .putString("characters_v2", charactersToJson(importedCharacters).toString())
                    .putString("sessions", importedSessions.toString())
                    .putString("session_owners", data.optJSONObject("session_owners")?.toString() ?: "{}")
                    .putString("session_titles", data.optJSONObject("session_titles")?.toString() ?: "{}")
                    .putString("active_sessions", data.optJSONObject("active_sessions")?.toString() ?: "{}")
                    .putString("world_book", importedEntries.toString())
                    .putString("world_projects", importedWorlds.toString())
                    .putString("selected_world_id", data.optString("selected_world_id"))
                    .putString("thread_world_selections", importedThreadWorldSelections.toString())
                    .putString("thread_memories", data.optJSONObject("thread_memories")?.toString() ?: "{}")
                    .putString("memory_summary_counts", data.optJSONObject("memory_summary_counts")?.toString() ?: "{}")
                    .putString("thread_interaction_modes", data.optJSONObject("interaction_modes")?.toString() ?: "{}")
                    .putString("thread_scene_notes", data.optJSONObject("scene_notes")?.toString() ?: "{}")
                    .putString("chat_wallpaper_uri", data.optString("chat_wallpaper_uri"))
                val settings = data.optJSONObject("settings") ?: JSONObject()
                if (settings.has("primaryBaseUrl")) editor.putString("primaryBaseUrl", settings.optString("primaryBaseUrl"))
                if (settings.has("primaryModel")) editor.putString("primaryModel", settings.optString("primaryModel"))
                if (settings.has("backupBaseUrl")) editor.putString("backupBaseUrl", settings.optString("backupBaseUrl"))
                if (settings.has("backupModel")) editor.putString("backupModel", settings.optString("backupModel"))
                if (settings.has("activeModelSlot")) editor.putInt("activeModelSlot", settings.optInt("activeModelSlot"))
                if (settings.has("temperature")) editor.putFloat("temperature", settings.optDouble("temperature", 0.9).toFloat())
                if (settings.has("topP")) editor.putFloat("topP", settings.optDouble("topP", 1.0).toFloat())
                if (settings.has("maxTokens")) editor.putInt("maxTokens", settings.optInt("maxTokens", 1200))
                if (settings.has("contextLimit")) editor.putInt("contextLimit", settings.optInt("contextLimit", 24))
                if (settings.has("autoMemoryEnabled")) editor.putBoolean("autoMemoryEnabled", settings.optBoolean("autoMemoryEnabled", true))
                editor.apply()
                characters = loadCharacters(prefs)
                selectedId = data.optString("selected_character_id").takeIf { id -> characters.any { it.id == id } } ?: characters.first().id
                primaryBaseUrl = prefs.getString("primaryBaseUrl", primaryBaseUrl) ?: primaryBaseUrl
                primaryModel = prefs.getString("primaryModel", primaryModel) ?: primaryModel
                backupBaseUrl = prefs.getString("backupBaseUrl", backupBaseUrl) ?: backupBaseUrl
                backupModel = prefs.getString("backupModel", backupModel) ?: backupModel
                activeModelSlot = prefs.getInt("activeModelSlot", activeModelSlot)
                temperatureText = prefs.getFloat("temperature", 0.9f).toString()
                topPText = prefs.getFloat("topP", 1f).toString()
                maxTokensText = prefs.getInt("maxTokens", 1200).toString()
                contextLimitText = prefs.getInt("contextLimit", 24).toString()
                autoMemoryEnabled = prefs.getBoolean("autoMemoryEnabled", true)
                sessions = loadSessions(prefs, characters)
                sessionOwners = loadStringMap(prefs, "session_owners")
                sessionTitles = loadStringMap(prefs, "session_titles")
                activeSessions = loadStringMap(prefs, "active_sessions")
                entries = loadWorldBook(prefs)
                worlds = loadWorldProjects(prefs)
                selectedWorldId = prefs.getString("selected_world_id", "") ?: ""
                val restoredWorldSelections = loadStringMap(prefs, "thread_world_selections")
                threadWorldSelections = sessions.keys.associateWith { threadId ->
                    restoredWorldSelections[threadId] ?: selectedWorldId
                }
                threadMemories = loadStringMap(prefs, "thread_memories")
                memorySummaryCounts = loadStringMap(prefs, "memory_summary_counts")
                interactionModes = loadStringMap(prefs, "thread_interaction_modes")
                sceneNotes = loadStringMap(prefs, "thread_scene_notes")
                chatWallpaperUri = prefs.getString("chat_wallpaper_uri", null)
                status = "完整备份恢复成功：角色 " + characters.size + " 个、剧情线 " + sessions.size + " 条、世界书 " + entries.size + " 条"
                tab = 0
            } catch (e: Exception) {
                status = "恢复失败：" + (e.message ?: "备份文件无效")
            }
        }
    }

    fun send() {
        val question = draft.trim()
        if (question.isEmpty() || busy) return
        if (activeApiKey.isBlank()) {
            tab = 3
            status = "请先填写 API Key"
            return
        }
        val history = messages + ChatMessage("user", question)
        if ((sessionTitles[activeThreadId] ?: "默认对话").startsWith("新剧情线") || sessionTitles[activeThreadId] == null || sessionTitles[activeThreadId] == "默认对话") {
            sessionTitles = sessionTitles + (activeThreadId to question.take(24))
            persistThreadMetadata()
        }
        saveSessions(sessions + (activeThreadId to history))
        draft = ""
        busy = true
        status = "正在连接 AI…"
        val activeEntries = entries.filter { entry ->
            entry.enabled && worldEntryMatches(entry, question, history)
        }.sortedByDescending { it.priority }
        val systemPrompt = buildSystemPrompt(selectedCharacter, activeEntries, selectedWorld, threadMemories[activeThreadId].orEmpty(), activeInteractionMode, sceneNotes[activeThreadId].orEmpty())
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    requestAI(activeBaseUrl, activeApiKey, activeModel, systemPrompt, history, temperatureText.toFloatOrNull()?.coerceIn(0f, 2f) ?: 0.9f, topPText.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f, maxTokensText.toIntOrNull()?.coerceIn(64, 8192) ?: 1200, contextLimitText.toIntOrNull()?.coerceIn(2, 200) ?: 24)
                }
                val latest = (sessions[activeThreadId] ?: history) + ChatMessage("assistant", answer)
                saveSessions(sessions + (activeThreadId to latest))
                if (autoMemoryEnabled && latest.size - (memorySummaryCounts[activeThreadId]?.toIntOrNull() ?: 0) >= 12) {
                    try {
                        status = "回复完成，正在整理剧情记忆…"
                        val memoryPrompt = buildString {
                            appendLine("你是长期剧情记忆整理器。请把已有记忆与新增对话整合成一份精炼、准确、可持续更新的记忆。")
                            appendLine("保留：人物身份与关系、用户明确表达的偏好和事实、重要事件及先后顺序、地点与物品、已作出的承诺、当前目标、未解决线索、不能改变的世界设定。")
                            appendLine("删除重复、寒暄和无关细节；区分已确认事实与猜测；不得编造。使用简洁中文分段，控制在 1200 字以内。只输出更新后的完整记忆，不要解释。")
                            val oldMemory = threadMemories[activeThreadId].orEmpty()
                            if (oldMemory.isNotBlank()) appendLine("\n【已有记忆】\n$oldMemory")
                        }
                        val summarized = withContext(Dispatchers.IO) {
                            requestAI(activeBaseUrl, activeApiKey, activeModel, memoryPrompt, latest.takeLast(36), 0.2f, 0.9f, 900, 36)
                        }
                        if (summarized.isNotBlank()) saveThreadMemory(activeThreadId, summarized.take(6000), latest.size)
                    } catch (_: Exception) {
                        status = "回复完成（本次自动记忆整理未成功，下次会重试）"
                    }
                }
                if (!status.startsWith("回复完成（本次自动记忆")) status = if (activeEntries.isEmpty()) "回复完成" else "回复完成 · 已触发 ${activeEntries.size} 条世界书"
            } catch (e: Exception) {
                status = "请求失败：" + (e.message ?: "未知错误")
            } finally {
                busy = false
            }
        }
    }

    fun regenerate(messageIndex: Int) {
        if (busy || messageIndex !in messages.indices || messages[messageIndex].role != "assistant") return
        if (activeApiKey.isBlank()) {
            tab = 3
            status = "请先填写 API Key"
            return
        }
        val history = messages.take(messageIndex)
        clearThreadMemory(activeThreadId)
        saveSessions(sessions + (activeThreadId to history))
        busy = true
        status = "正在重新生成回复…"
        val question = history.lastOrNull { it.role == "user" }?.content.orEmpty()
        val activeEntries = entries.filter { entry ->
            entry.enabled && worldEntryMatches(entry, question, history)
        }.sortedByDescending { it.priority }
        val systemPrompt = buildSystemPrompt(selectedCharacter, activeEntries, selectedWorld, threadMemories[activeThreadId].orEmpty(), activeInteractionMode, sceneNotes[activeThreadId].orEmpty())
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    requestAI(activeBaseUrl, activeApiKey, activeModel, systemPrompt, history, temperatureText.toFloatOrNull()?.coerceIn(0f, 2f) ?: 0.9f, topPText.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f, maxTokensText.toIntOrNull()?.coerceIn(64, 8192) ?: 1200, contextLimitText.toIntOrNull()?.coerceIn(2, 200) ?: 24)
                }
                val latest = sessions[activeThreadId] ?: history
                saveSessions(sessions + (activeThreadId to (latest + ChatMessage("assistant", answer))))
                status = "已重新生成回复"
            } catch (e: Exception) {
                status = "重新生成失败：" + (e.message ?: "未知错误")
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
                            Text("角色 · 世界 · 故事", fontSize = 11.sp, color = Color.LightGray)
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
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Text("书") }, label = { Text("世界书") })
                    NavigationBarItem(selected = tab == 4, onClick = { tab = 4 }, icon = { Text("境") }, label = { Text("世界") })
                    NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Text("设") }, label = { Text("设置") })
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                if (tab != 0) {
                    if (wallpaperBitmap != null) {
                        Image(bitmap = wallpaperBitmap!!.asImageBitmap(), contentDescription = "全局背景",
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = wallpaperOpacity)
                        Box(Modifier.fillMaxSize().background(Color(0xB30C0B16)))
                    } else {
                        Box(Modifier.fillMaxSize().background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xFF12111D), Color(0xFF211A32), Color(0xFF101820))
                            )
                        ))
                    }
                }
            when (tab) {
                0 -> Box(Modifier.fillMaxSize().padding(padding)) {
                    if (wallpaperBitmap != null) {
                        Image(bitmap = wallpaperBitmap!!.asImageBitmap(), contentDescription = "聊天背景",
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = wallpaperOpacity)
                        Box(Modifier.fillMaxSize().background(Color(0x990C0B16)))
                    } else {
                        Box(Modifier.fillMaxSize().background(Color(0xFF12111D)))
                    }
                    Column(Modifier.fillMaxSize().padding(12.dp)) {
                    Row {
                        Text("当前角色：", color = Color.LightGray)
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { expanded = true }) { Text(selectedCharacter.name) }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                characters.forEach { character ->
                                    DropdownMenuItem(text = { Text(character.name) }, onClick = {
                                        selectedId = character.id
                                        expanded = false
                                    })
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            pendingChatExport = buildString {
                                appendLine("角色：" + selectedCharacter.name)
                                appendLine("剧情线：" + (sessionTitles[activeThreadId] ?: "默认对话"))
                                appendLine("导出时间：" + java.time.LocalDateTime.now())
                                appendLine("----------------------------------------")
                                messages.forEach { message ->
                                    appendLine(if (message.role == "user") "用户：" else "角色：" + selectedCharacter.name)
                                    appendLine(message.content)
                                    appendLine()
                                }
                            }
                            chatExportLauncher.launch(selectedCharacter.name + "_对话.txt")
                        }, enabled = messages.isNotEmpty()) { Text("导出") }
                        TextButton(onClick = {
                            saveSessions(sessions + (activeThreadId to emptyList()))
                            clearThreadMemory(activeThreadId)
                            status = "当前剧情线的对话已清空"
                        }) { Text("清空") }
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        var threadMenu by remember { mutableStateOf(false) }
                        Text("剧情线：", color = Color.LightGray)
                        Box {
                            TextButton(onClick = { threadMenu = true }) { Text(sessionTitles[activeThreadId] ?: "默认对话") }
                            DropdownMenu(expanded = threadMenu, onDismissRequest = { threadMenu = false }) {
                                characterThreads.forEach { threadId ->
                                    DropdownMenuItem(text = { Text(sessionTitles[threadId] ?: "默认对话") }, onClick = {
                                        activeSessions = activeSessions + (selectedCharacter.id to threadId)
                                        persistThreadMetadata()
                                        threadMenu = false
                                    })
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val newId = UUID.randomUUID().toString()
                            val opening = (listOf(selectedCharacter.firstMessage) + selectedCharacter.alternateGreetings).map { it.trim() }.filter { it.isNotEmpty() }.randomOrNull().orEmpty()
                            val openingMessages = if (opening.isNotEmpty()) listOf(ChatMessage("assistant", opening)) else emptyList()
                            sessions = sessions + (newId to openingMessages)
                            sessionOwners = sessionOwners + (newId to selectedCharacter.id)
                            sessionTitles = sessionTitles + (newId to "新剧情线 ${characterThreads.size + 1}")
                            threadWorldSelections = threadWorldSelections + (newId to activeThreadWorldId)
                            activeSessions = activeSessions + (selectedCharacter.id to newId)
                            prefs.edit().putString("sessions", sessionsToJson(sessions).toString())
                                .putString("thread_world_selections", JSONObject(threadWorldSelections).toString()).apply()
                            persistThreadMetadata()
                            draft = ""
                            status = if (opening.isNotEmpty()) "新剧情线已创建，已载入角色开场白" else "已创建独立剧情线"
                        }, enabled = !busy) { Text("＋ 新建") }
                        if (characterThreads.size > 1) TextButton(onClick = {
                            sessions = sessions - activeThreadId
                            sessionOwners = sessionOwners - activeThreadId
                            sessionTitles = sessionTitles - activeThreadId
                            threadMemories = threadMemories - activeThreadId
                            memorySummaryCounts = memorySummaryCounts - activeThreadId
                            interactionModes = interactionModes - activeThreadId
                            sceneNotes = sceneNotes - activeThreadId
                            threadWorldSelections = threadWorldSelections - activeThreadId
                            val remaining = characterThreads.filterNot { it == activeThreadId }
                            activeSessions = activeSessions + (selectedCharacter.id to remaining.first())
                            prefs.edit()
                                .putString("sessions", sessionsToJson(sessions).toString())
                                .putString("thread_memories", JSONObject(threadMemories).toString())
                                .putString("memory_summary_counts", JSONObject(memorySummaryCounts).toString())
                                .putString("thread_interaction_modes", JSONObject(interactionModes).toString())
                                .putString("thread_scene_notes", JSONObject(sceneNotes).toString())
                                .putString("thread_world_selections", JSONObject(threadWorldSelections).toString())
                                .apply()
                            persistThreadMetadata()
                            status = "已删除当前剧情线及其记忆、场景数据"
                        }, enabled = !busy) { Text("删除") }
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("互动模式：", color = Color.LightGray)
                        var modeMenu by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { modeMenu = true }) { Text(activeInteractionMode) }
                            DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                                listOf("沉浸角色扮演", "共同叙事", "自由聊天", "旁白主持").forEach { mode ->
                                    DropdownMenuItem(text = { Text(mode) }, onClick = {
                                        interactionModes = interactionModes + (activeThreadId to mode)
                                        prefs.edit().putString("thread_interaction_modes", JSONObject(interactionModes).toString()).apply()
                                        modeMenu = false
                                    })
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = sceneDraft,
                        onValueChange = {
                            sceneDraft = it
                            sceneNotes = sceneNotes + (activeThreadId to it)
                            prefs.edit().putString("thread_scene_notes", JSONObject(sceneNotes).toString()).apply()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("当前场景 / 本轮环境（按剧情线保存）") },
                        placeholder = { Text("例如：深夜的竹林小屋，窗外下着雨……") },
                        maxLines = 2,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                    )
                    val scenePresets = listOf(
                        "日常" to "当前为日常互动场景。保持人物关系与生活细节连续，避免无故引入重大冲突。",
                        "夜晚" to "当前为夜间场景。注意光线、声音、温度与人物的细微动作，维持安静或紧张的氛围。",
                        "旅途" to "当前处于旅途之中。结合沿途环境、路程变化、同行者状态与途中遭遇推进互动。",
                        "战斗" to "当前为战斗场景。清晰描写双方位置、动作、攻防结果与环境影响，遵守既定能力规则，不替用户决定行动。",
                        "探索" to "当前为探索场景。突出可观察线索、空间结构、潜在风险与可供用户选择的行动方向。"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(scenePresets) { (name, preset) ->
                            AssistChip(
                                onClick = {
                                    sceneDraft = preset
                                    sceneNotes = sceneNotes + (activeThreadId to preset)
                                    prefs.edit().putString("thread_scene_notes", JSONObject(sceneNotes).toString()).apply()
                                },
                                label = { Text(name) }
                            )
                        }
                    }
                    Row {
                        Text("当前模型：", color = Color.LightGray)
                        var modelMenu by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { modelMenu = true }) { Text(if (activeModelSlot == 1) "主模型" else "备用模型") }
                            DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                                DropdownMenuItem(text = { Text("主模型") }, onClick = { activeModelSlot = 1; prefs.edit().putInt("activeModelSlot", 1).apply(); modelMenu = false })
                                DropdownMenuItem(text = { Text("备用模型") }, onClick = { activeModelSlot = 2; prefs.edit().putInt("activeModelSlot", 2).apply(); modelMenu = false })
                            }
                        }
                    }
                    Row {
                        Text("当前世界：", color = Color.LightGray)
                        var worldMenu by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { worldMenu = true }) { Text(selectedWorld?.name ?: "不绑定世界") }
                            DropdownMenu(expanded = worldMenu, onDismissRequest = { worldMenu = false }) {
                                DropdownMenuItem(text = { Text("不绑定世界") }, onClick = {
                                    setActiveThreadWorld("")
                                    worldMenu = false
                                })
                                worlds.forEach { world ->
                                    DropdownMenuItem(text = { Text(world.name) }, onClick = {
                                        setActiveThreadWorld(world.id)
                                        worldMenu = false
                                    })
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(
                            if (threadMemories[activeThreadId].isNullOrBlank()) "剧情记忆：尚未生成" else "剧情记忆：已整理 ${memorySummaryCounts[activeThreadId] ?: "0"} 条消息",
                            color = Color.Gray, fontSize = 11.sp, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            threadMemoryDraft = threadMemories[activeThreadId].orEmpty()
                            showThreadMemoryDialog = true
                        }) { Text("查看 / 编辑记忆") }
                    }
                    if (showThreadMemoryDialog) {
                        AlertDialog(
                            onDismissRequest = { showThreadMemoryDialog = false },
                            title = { Text("当前剧情线记忆") },
                            text = {
                                OutlinedTextField(
                                    value = threadMemoryDraft,
                                    onValueChange = { threadMemoryDraft = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 6,
                                    maxLines = 12,
                                    label = { Text("可手动修正 AI 整理的记忆") }
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    saveThreadMemory(activeThreadId, threadMemoryDraft.trim(), sessions[activeThreadId]?.size ?: 0)
                                    showThreadMemoryDialog = false
                                    status = "剧情记忆已保存"
                                }) { Text("保存") }
                            },
                            dismissButton = {
                                Row {
                                    TextButton(onClick = {
                                        clearThreadMemory(activeThreadId)
                                        threadMemoryDraft = ""
                                        showThreadMemoryDialog = false
                                        status = "当前剧情线记忆已清空"
                                    }) { Text("清空记忆") }
                                    TextButton(onClick = { showThreadMemoryDialog = false }) { Text("取消") }
                                }
                            }
                        )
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
                                        Text(selectedCharacter.firstMessage.ifBlank { "选择角色，开始一段新的对话。" }, color = Color.LightGray)
                                    }
                                }
                            }
                        }
                        itemsIndexed(messages) { index, message ->
                            val isUser = message.role == "user"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                                verticalAlignment = androidx.compose.ui.Alignment.Top
                            ) {
                                if (!isUser) {
                                    CharacterAvatar(selectedCharacter.avatarUri, 34)
                                    Spacer(Modifier.width(7.dp))
                                }
                                var messageMenuExpanded by remember(activeThreadId, index) { mutableStateOf(false) }
                                Card(
                                    modifier = Modifier.fillMaxWidth(0.88f).combinedClickable(
                                        onClick = {},
                                        onLongClick = { messageMenuExpanded = true }
                                    ),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isUser) Color(0xFF514078) else Color(0xFF252535)
                                    )
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(
                                            if (isUser) "你" else selectedCharacter.name,
                                            color = if (isUser) Color(0xFFD8C9FF) else Color(0xFFB9A3FF),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(message.content, color = Color.White)
                                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                            TextButton(onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("message", message.content))
                                                status = "消息已复制"
                                            }) { Text("复制") }
                                            if (isUser) {
                                                TextButton(enabled = !busy, onClick = {
                                                    draft = message.content
                                                    clearThreadMemory(activeThreadId)
                                                    saveSessions(sessions + (activeThreadId to messages.take(index)))
                                                    status = "已载入编辑；修改后重新发送即可"
                                                }) { Text("编辑") }
                                            } else {
                                                TextButton(enabled = !busy, onClick = { regenerate(index) }) { Text("重新生成") }
                                            }
                                            TextButton(enabled = !busy, onClick = {
                                                clearThreadMemory(activeThreadId)
                                                    saveSessions(sessions + (activeThreadId to messages.take(index)))
                                                status = "已删除此条消息及后续内容"
                                            }) { Text("删除后续") }
                                        }
                                        DropdownMenu(
                                            expanded = messageMenuExpanded,
                                            onDismissRequest = { messageMenuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("复制消息") },
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("message", message.content))
                                                    messageMenuExpanded = false
                                                    status = "消息已复制"
                                                }
                                            )
                                            if (isUser) {
                                                DropdownMenuItem(
                                                    text = { Text("编辑并从此处继续") },
                                                    enabled = !busy,
                                                    onClick = {
                                                        draft = message.content
                                                        clearThreadMemory(activeThreadId)
                                                    saveSessions(sessions + (activeThreadId to messages.take(index)))
                                                        messageMenuExpanded = false
                                                        status = "已载入编辑；修改后重新发送即可"
                                                    }
                                                )
                                            } else {
                                                DropdownMenuItem(
                                                    text = { Text("重新生成回复") },
                                                    enabled = !busy,
                                                    onClick = {
                                                        messageMenuExpanded = false
                                                        regenerate(index)
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("删除此条及后续内容") },
                                                enabled = !busy,
                                                onClick = {
                                                    clearThreadMemory(activeThreadId)
                                                    saveSessions(sessions + (activeThreadId to messages.take(index)))
                                                    messageMenuExpanded = false
                                                    status = "已删除此条消息及后续内容"
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text(status, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(vertical = 5.dp))
                    Row {
                        OutlinedTextField(
                            value = draft, onValueChange = { draft = it },
                            modifier = Modifier.weight(1f), placeholder = { Text("输入消息…") }, maxLines = 4
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { send() }, enabled = !busy && draft.isNotBlank()) {
                            Text(if (busy) "…" else "发送")
                        }
                    }
                    }
                }
                1 -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("角色卡", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("导入") }
                        Button(onClick = { editingCharacter = null; showCharacterEditor = true }) { Text("＋ 创建") }
                    }
                    Text("支持完整角色设定、关系动机、表达风格、开场白及 V2 角色卡导入导出。已内置示例角色：灵儿。", color = Color.Gray, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    var characterQuery by remember { mutableStateOf("") }
                    var selectedCharacterTag by remember { mutableStateOf("全部") }
                    OutlinedTextField(
                        value = characterQuery,
                        onValueChange = { characterQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("搜索角色名称、简介或标签") },
                        placeholder = { Text("输入角色名或标签") }
                    )
                    val characterTags = listOf("全部") + characters.flatMap { it.tags }.distinct().sorted()
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        items(characterTags) { tag ->
                            FilterChip(
                                selected = selectedCharacterTag == tag,
                                onClick = { selectedCharacterTag = tag },
                                label = { Text(tag) }
                            )
                        }
                    }
                    val filteredCharacters = characters.filter { character ->
                        val query = characterQuery.trim()
                        val matchesQuery = query.isEmpty() || character.name.contains(query, ignoreCase = true) ||
                            character.description.contains(query, ignoreCase = true) ||
                            character.personality.contains(query, ignoreCase = true) ||
                            character.tags.any { it.contains(query, ignoreCase = true) }
                        val matchesTag = selectedCharacterTag == "全部" || character.tags.any { it.equals(selectedCharacterTag, ignoreCase = true) }
                        matchesQuery && matchesTag
                    }
                    Text("显示 ${filteredCharacters.size} / ${characters.size} 个角色", color = Color.Gray, fontSize = 11.sp)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filteredCharacters, key = { it.id }) { character ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CharacterCover(character.coverUri, 92)
                                    }
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        CharacterAvatar(character.avatarUri, 52)
                                        Spacer(Modifier.width(10.dp))
                                        Text(character.name, color = Color.White, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            pendingExport = exportCharacterCard(character, entries)
                                            exportLauncher.launch("${character.name}.json")
                                        }) { Text("导出") }
                                        TextButton(onClick = {
                                            val copy = character.copy(id = UUID.randomUUID().toString(), name = character.name + "（副本）")
                                            saveCharacters(characters + copy)
                                            selectedId = copy.id
                                            status = "已复制角色卡：" + copy.name
                                        }) { Text("复制") }
                                        TextButton(onClick = { editingCharacter = character; showCharacterEditor = true }) { Text("编辑") }
                                    }
                                    Text(character.description.ifBlank { character.personality.ifBlank { "尚未填写角色简介" } },
                                        color = Color.LightGray, fontSize = 12.sp, maxLines = 2)
                                    if (character.tags.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            items(character.tags) { tag ->
                                                Surface(color = Color(0xFF39334F), shape = RoundedCornerShape(50)) {
                                                    Text(tag, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                        color = Color(0xFFD4C6FF), fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    }
                                    Row {
                                        TextButton(onClick = { selectedId = character.id; tab = 0 }) { Text("开始对话") }
                                        if (characters.size > 1) TextButton(onClick = {
                                            val ownedThreads = sessions.keys.filter { sessionOwners[it] == character.id }.toSet()
                                            sessions = sessions - ownedThreads
                                            sessionOwners = sessionOwners - ownedThreads
                                            sessionTitles = sessionTitles - ownedThreads
                                            activeSessions = activeSessions - character.id
                                            threadMemories = threadMemories - ownedThreads
                                            memorySummaryCounts = memorySummaryCounts - ownedThreads
                                            interactionModes = interactionModes - ownedThreads
                                            sceneNotes = sceneNotes - ownedThreads
                                            threadWorldSelections = threadWorldSelections - ownedThreads
                                            prefs.edit()
                                                .putString("sessions", sessionsToJson(sessions).toString())
                                                .putString("thread_memories", JSONObject(threadMemories).toString())
                                                .putString("memory_summary_counts", JSONObject(memorySummaryCounts).toString())
                                                .putString("thread_interaction_modes", JSONObject(interactionModes).toString())
                                                .putString("thread_scene_notes", JSONObject(sceneNotes).toString())
                                                .putString("thread_world_selections", JSONObject(threadWorldSelections).toString())
                                                .apply()
                                            persistThreadMetadata()
                                            saveCharacters(characters.filterNot { it.id == character.id })
                                            status = "角色及其剧情线数据已删除"
                                        }) { Text("删除") }
                                    }
                                }
                            }
                        }
                    }
                    if (showCharacterEditor) {
                        CharacterEditorDialog(
                            initial = editingCharacter,
                            onDismiss = { showCharacterEditor = false },
                            onSave = { card ->
                                val next = if (editingCharacter == null) characters + card
                                    else characters.map { if (it.id == card.id) card else it }
                                saveCharacters(next)
                                selectedId = card.id
                                showCharacterEditor = false
                                status = "角色卡已保存"
                            }
                        )
                    }
                }
                2 -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("世界书", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { editingEntry = null; showWorldEditor = true }) { Text("＋ 条目") }
                    }
                    Text("当对话内容命中关键词时，条目内容会作为背景信息注入 AI。", color = Color.Gray, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    var worldBookQuery by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = worldBookQuery, onValueChange = { worldBookQuery = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("搜索名称、关键词或内容") }
                    )
                    Text("共 ${entries.size} 条 · 已启用 ${entries.count { it.enabled }} 条 · 优先级高的条目先注入",
                        color = Color.Gray, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(entries.filter { entry ->
                            worldBookQuery.isBlank() || entry.name.contains(worldBookQuery, true) ||
                                entry.keys.any { it.contains(worldBookQuery, true) } ||
                                entry.content.contains(worldBookQuery, true)
                        }.sortedByDescending { it.priority }, key = { it.id }) { entry ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text(entry.name, color = Color.White, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        Switch(checked = entry.enabled, onCheckedChange = { checked ->
                                            saveEntries(entries.map { if (it.id == entry.id) it.copy(enabled = checked) else it })
                                        })
                                    }
                                    Text("关键词：${entry.keys.joinToString("、")}", color = Color(0xFFB69CFF), fontSize = 12.sp)
                                    Text("优先级 ${entry.priority} · ${entry.matchMode} · ${if (entry.caseSensitive) "区分大小写" else "忽略大小写"} · 注入上限 ${entry.maxChars} 字",
                                        color = Color.Gray, fontSize = 10.sp)
                                    Text(entry.content, color = Color.LightGray, fontSize = 12.sp, maxLines = 3)
                                    TextButton(onClick = { editingEntry = entry; showWorldEditor = true }) { Text("编辑条目") }
                                }
                            }
                        }
                    }
                    if (showWorldEditor) {
                        WorldEntryDialog(
                            initial = editingEntry,
                            onDismiss = { showWorldEditor = false },
                            onSave = { entry ->
                                val next = if (editingEntry == null) entries + entry
                                    else entries.map { if (it.id == entry.id) entry else it }
                                saveEntries(next)
                                showWorldEditor = false
                                status = "世界书条目已保存"
                            },
                            onDelete = {
                                if (editingEntry != null) saveEntries(entries.filterNot { it.id == editingEntry!!.id })
                                showWorldEditor = false
                            }
                        )
                    }
                }
                4 -> Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("世界建造器", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { editingWorldProject = null; showWorldProjectEditor = true }) { Text("＋ 创建世界") }
                    }
                    Text("建立独立世界观，并在对话中选择世界，将设定注入 AI 上下文。", color = Color.Gray, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(worlds, key = { it.id }) { world ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text(world.name, color = Color.White, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = { setActiveThreadWorld(world.id); tab = 0 }) { Text("用于当前剧情线") }
                                        TextButton(onClick = { editingWorldProject = world; showWorldProjectEditor = true }) { Text("编辑") }
                                    }
                                    Text(world.genre.ifBlank { "未设置题材" }, color = Color(0xFFB69CFF), fontSize = 12.sp)
                                    Text(world.premise.ifBlank { "尚未填写世界概述" }, color = Color.LightGray, maxLines = 3, fontSize = 12.sp)
                                    Text("规则 ${world.rules.length} 字 · 地点 ${world.locations.length} 字 · 势力 ${world.factions.length} 字", color = Color.Gray, fontSize = 11.sp)
                                    Text("人物 ${world.characters.length} 字 · 种族 ${world.species.length} 字 · 生灵 ${world.creatures.length} 字 · 物品 ${world.artifacts.length} 字",
                                        color = Color.Gray, fontSize = 11.sp)
                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text("结构化档案：${world.records.size} 条", color = Color(0xFFB69CFF), fontSize = 11.sp, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { managingWorldId = world.id }) { Text("管理条目") }
                                    }
                                }
                            }
                        }
                    }
                    if (showWorldProjectEditor) {
                        WorldProjectEditorDialog(
                            initial = editingWorldProject,
                            onDismiss = { showWorldProjectEditor = false },
                            onSave = { world ->
                                val next = if (editingWorldProject == null) worlds + world
                                    else worlds.map { if (it.id == world.id) world else it }
                                saveWorldProjects(next)
                                showWorldProjectEditor = false
                                status = "世界设定已保存"
                            },
                            onDelete = {
                                editingWorldProject?.let { saveWorldProjects(worlds.filterNot { item -> item.id == it.id }) }
                                showWorldProjectEditor = false
                            }
                        )
                    }
                    val managedWorld = worlds.firstOrNull { it.id == managingWorldId }
                    if (managedWorld != null) {
                        WorldRecordManagerDialog(
                            world = managedWorld,
                            onDismiss = { managingWorldId = null },
                            onAdd = { editingWorldRecord = null; showWorldRecordEditor = true },
                            onEdit = { record -> editingWorldRecord = record; showWorldRecordEditor = true }
                        )
                    }
                    if (showWorldRecordEditor && managedWorld != null) {
                        WorldRecordEditorDialog(
                            initial = editingWorldRecord,
                            onDismiss = { showWorldRecordEditor = false },
                            onSave = { record ->
                                val updatedRecords = if (editingWorldRecord == null) managedWorld.records + record
                                    else managedWorld.records.map { if (it.id == record.id) record else it }
                                saveWorldProjects(worlds.map { if (it.id == managedWorld.id) it.copy(records = updatedRecords) else it })
                                showWorldRecordEditor = false
                                status = "世界档案已保存"
                            },
                            onDelete = {
                                editingWorldRecord?.let { target ->
                                    saveWorldProjects(worlds.map { if (it.id == managedWorld.id) it.copy(records = it.records.filterNot { item -> item.id == target.id }) else it })
                                }
                                showWorldRecordEditor = false
                            }
                        )
                    }
                }
                else -> Column(
                    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("外观与背景", color = Color(0xFFB69CFF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("聊天背景支持从手机相册选择图片。图片仅保存在本机引用中，不会上传到服务器。",
                        color = Color.LightGray, fontSize = 12.sp)
                    if (wallpaperBitmap != null) {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252535))) {
                            Image(bitmap = wallpaperBitmap!!.asImageBitmap(), contentDescription = "当前聊天背景预览",
                                modifier = Modifier.fillMaxWidth().height(132.dp), contentScale = ContentScale.Crop)
                        }
                    } else {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252535))) {
                            Box(Modifier.fillMaxWidth().height(112.dp).background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(Color(0xFF17152A), Color(0xFF49366D), Color(0xFF183B43))
                                )), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                    Text("幻境 · 默认星雾", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    Text("深紫星雾与青色微光", color = Color.LightGray, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { wallpaperPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) {
                            Text("从相册选择背景")
                        }
                        OutlinedButton(onClick = {
                            chatWallpaperUri = null
                            prefs.edit().remove("chat_wallpaper_uri").apply()
                            status = "已恢复默认背景"
                        }, modifier = Modifier.weight(1f)) { Text("恢复默认") }
                    }
                    Text("背景图片显示强度：${(wallpaperOpacity * 100).toInt()}%", color = Color.LightGray, fontSize = 12.sp)
                    Slider(value = wallpaperOpacity, onValueChange = {
                        wallpaperOpacity = it
                        prefs.edit().putFloat("chat_wallpaper_opacity", it).apply()
                    }, valueRange = 0.08f..0.72f)
                    Divider(color = Color.DarkGray)
                    Text("AI 接口设置", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("仅保留两个独立接口：主模型与备用模型。聊天页可随时切换。",
                        color = Color.LightGray, fontSize = 13.sp)
                    Text("主模型", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold)
                    OutlinedTextField(primaryBaseUrl, { primaryBaseUrl = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("主模型 Base URL") }, singleLine = true)
                    OutlinedTextField(primaryApiKey, { primaryApiKey = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("主模型 API Key") }, singleLine = true)
                    OutlinedTextField(primaryModel, { primaryModel = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("主模型名称") }, singleLine = true)
                    Divider(color = Color.DarkGray)
                    Text("备用模型", color = Color(0xFF8ED8D0), fontWeight = FontWeight.Bold)
                    OutlinedTextField(backupBaseUrl, { backupBaseUrl = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("备用模型 Base URL") }, singleLine = true)
                    OutlinedTextField(backupApiKey, { backupApiKey = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("备用模型 API Key") }, singleLine = true)
                    OutlinedTextField(backupModel, { backupModel = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("备用模型名称") }, singleLine = true)
                    Divider(color = Color.DarkGray)
                    Text("自动长期记忆", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("按剧情线独立整理记忆", color = Color.White)
                            Text("每新增约 12 条消息自动总结一次；会额外调用当前模型，可能产生 API 用量。", color = Color.Gray, fontSize = 12.sp)
                        }
                        Switch(checked = autoMemoryEnabled, onCheckedChange = {
                            autoMemoryEnabled = it
                            prefs.edit().putBoolean("autoMemoryEnabled", it).apply()
                        })
                    }
                    Text("高级对话参数", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold)
                    Text("参数由当前选中的主模型或备用模型使用。不同服务商对参数的支持可能略有差异。",
                        color = Color.Gray, fontSize = 12.sp)
                    OutlinedTextField(temperatureText, { temperatureText = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Temperature（0–2，默认 0.9）") }, singleLine = true)
                    OutlinedTextField(topPText, { topPText = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Top P（0–1，默认 1）") }, singleLine = true)
                    OutlinedTextField(maxTokensText, { maxTokensText = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("最大回复 Token（64–8192，默认 1200）") }, singleLine = true)
                    OutlinedTextField(contextLimitText, { contextLimitText = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("上下文消息数量（2–200，默认 24）") }, singleLine = true)
                    Button(onClick = {
                        prefs.edit()
                            .putString("primaryBaseUrl", primaryBaseUrl.trim().trimEnd('/'))
                            .putString("primaryApiKey", primaryApiKey.trim())
                            .putString("primaryModel", primaryModel.trim())
                            .putString("backupBaseUrl", backupBaseUrl.trim().trimEnd('/'))
                            .putString("backupApiKey", backupApiKey.trim())
                            .putString("backupModel", backupModel.trim())
                            .putInt("activeModelSlot", activeModelSlot)
                            .putFloat("temperature", temperatureText.toFloatOrNull()?.coerceIn(0f, 2f) ?: 0.9f)
                            .putFloat("topP", topPText.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f)
                            .putInt("maxTokens", maxTokensText.toIntOrNull()?.coerceIn(64, 8192) ?: 1200)
                            .putInt("contextLimit", contextLimitText.toIntOrNull()?.coerceIn(2, 200) ?: 24)
                            .putString("baseUrl", primaryBaseUrl.trim().trimEnd('/'))
                            .putString("apiKey", primaryApiKey.trim())
                            .putString("model", primaryModel.trim()).apply()
                        status = "两个模型配置已保存在本机"
                    }, modifier = Modifier.fillMaxWidth()) { Text("保存两个模型配置") }
                    Text("当前使用：${if (activeModelSlot == 1) "主模型" else "备用模型"}", color = Color.LightGray)
                    Text(status, color = Color.Gray, fontSize = 12.sp)
                    Divider(color = Color.DarkGray)
                    Text("数据备份与恢复", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold)
                    Text("备份包含角色卡、全部剧情线、聊天记录、世界书、世界设定、长期记忆和场景互动。API Key 不会写入文件，恢复时保留本机现有密钥。",
                        color = Color.Gray, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val backupRoot = JSONObject().put("format", "huanjingai_backup")
                                .put("schema_version", 2)
                                .put("exported_at", java.time.Instant.now().toString())
                                .put("data", JSONObject()
                                    .put("characters", charactersToJson(characters))
                                    .put("selected_character_id", selectedId)
                                    .put("sessions", sessionsToJson(sessions))
                                    .put("session_owners", JSONObject(sessionOwners))
                                    .put("session_titles", JSONObject(sessionTitles))
                                    .put("active_sessions", JSONObject(activeSessions))
                                    .put("world_book", worldBookToJson(entries))
                                    .put("world_projects", worldProjectsToJson(worlds))
                                    .put("selected_world_id", selectedWorldId)
                                    .put("thread_world_selections", JSONObject(threadWorldSelections))
                                    .put("thread_memories", JSONObject(threadMemories))
                                    .put("memory_summary_counts", JSONObject(memorySummaryCounts))
                                    .put("interaction_modes", JSONObject(interactionModes))
                                    .put("scene_notes", JSONObject(sceneNotes))
                                    .put("chat_wallpaper_uri", chatWallpaperUri ?: "")
                                    .put("settings", JSONObject()
                                        .put("primaryBaseUrl", primaryBaseUrl)
                                        .put("primaryModel", primaryModel)
                                        .put("backupBaseUrl", backupBaseUrl)
                                        .put("backupModel", backupModel)
                                        .put("activeModelSlot", activeModelSlot)
                                        .put("temperature", temperatureText.toFloatOrNull() ?: 0.9f)
                                        .put("topP", topPText.toFloatOrNull() ?: 1f)
                                        .put("maxTokens", maxTokensText.toIntOrNull() ?: 1200)
                                        .put("contextLimit", contextLimitText.toIntOrNull() ?: 24)
                                        .put("autoMemoryEnabled", autoMemoryEnabled)))
                            try {
                                pendingBackupFile = createHuanjingBackup(context, backupRoot)
                                backupExportLauncher.launch("huanjingai_backup.hjbackup.zip")
                            } catch (e: Exception) {
                                status = "备份准备失败：" + (e.message ?: "请检查图片文件是否仍可访问")
                            }
                        }, modifier = Modifier.weight(1f)) { Text("导出完整备份") }
                        OutlinedButton(onClick = {
                            backupImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/json", "text/plain", "application/octet-stream"))
                        }, modifier = Modifier.weight(1f)) { Text("恢复完整备份") }
                    }
                    Text("API Key 仅保存在本机应用配置中。请勿分享包含密钥的应用数据。", color = Color.Gray, fontSize = 12.sp)
                    Text("上下文数量只影响发送给 AI 的最近消息，不会删除本地聊天记录。", color = Color.Gray, fontSize = 12.sp)
                    Text("幻境AI 0.8.0 · 角色封面", color = Color.Gray, fontSize = 12.sp)
                }
            }
            }
        }
    }
}



private fun createHuanjingBackup(context: Context, root: JSONObject): File {
    val data = root.getJSONObject("data")
    val images = linkedMapOf<String, String>()
    val cards = data.getJSONArray("characters")
    for (i in 0 until cards.length()) {
        val card = cards.getJSONObject(i)
        for (key in listOf("avatar_uri", "cover_uri")) {
            val original = card.optString(key)
            if (original.isNotBlank()) {
                val archivePath = addBackupImage(context, original, images)
                card.put(key, "hjbackup://$archivePath")
            }
        }
    }
    val wallpaper = data.optString("chat_wallpaper_uri")
    if (wallpaper.isNotBlank()) {
        val archivePath = addBackupImage(context, wallpaper, images)
        data.put("chat_wallpaper_uri", "hjbackup://$archivePath")
    }
    val target = File(context.cacheDir, "huanjingai-backup-${System.currentTimeMillis()}.zip")
    ZipOutputStream(BufferedOutputStream(FileOutputStream(target))).use { zip ->
        zip.putNextEntry(ZipEntry("backup.json"))
        zip.write(root.toString(2).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        images.forEach { (archivePath, sourceUri) ->
            val uri = Uri.parse(sourceUri)
            val input = context.contentResolver.openInputStream(uri) ?: return@forEach
            zip.putNextEntry(ZipEntry(archivePath))
            input.use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
    return target
}

private fun addBackupImage(context: Context, uriText: String, images: MutableMap<String, String>): String {
    try {
        val uri = Uri.parse(uriText)
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= 25 * 1024 * 1024) { "图片超过 25 MB，无法加入备份，请先压缩图片" }
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } ?: error("无法读取图片：$uriText。请重新选择该图片后再备份")
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val mime = context.contentResolver.getType(uri).orEmpty()
        val ext = when (mime.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/jpeg" -> "jpg"
            else -> "img"
        }
        val path = "images/$digest.$ext"
        images.putIfAbsent(path, uriText)
        return path
    } catch (e: Exception) {
        throw IllegalStateException("图片备份失败：${e.message ?: "未知错误"}", e)
    }
}

private fun readHuanjingBackup(context: Context, uri: Uri): JSONObject {
    val input = context.contentResolver.openInputStream(uri) ?: error("无法读取备份文件")
    val buffered = BufferedInputStream(input)
    buffered.mark(4)
    val signature = ByteArray(4)
    val count = buffered.read(signature)
    buffered.reset()
    val isZip = count >= 2 && signature[0] == 0x50.toByte() && signature[1] == 0x4b.toByte()
    if (!isZip) return JSONObject(buffered.bufferedReader().use { it.readText() })
    val imageRoot = File(context.filesDir, "restored_images").apply { mkdirs() }
    var totalBytes = 0L
    var backupJson: String? = null
    ZipInputStream(buffered).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name.replace('\\', '/')
            require(!entry.isDirectory && !name.startsWith("/") && !name.split('/').any { it == ".." }) { "备份包含不安全的文件路径" }
            if (name == "backup.json") {
                val jsonBytes = java.io.ByteArrayOutputStream().also { zip.copyTo(it) }.toByteArray()
                backupJson = String(jsonBytes, Charsets.UTF_8)
            } else if (name.startsWith("images/")) {
                val fileName = name.substringAfterLast('/')
                require(fileName.matches(Regex("[a-fA-F0-9]{64}\\.(png|jpg|webp|gif|img)"))) { "备份图片文件名无效" }
                val target = File(imageRoot, fileName)
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(8192)
                    var imageBytes = 0L
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        imageBytes += n
                        totalBytes += n
                        require(imageBytes <= 25L * 1024 * 1024 && totalBytes <= 100L * 1024 * 1024) { "备份图片总量超过限制" }
                        output.write(buffer, 0, n)
                    }
                }
            }
            zip.closeEntry()
        }
    }
    val root = JSONObject(backupJson ?: error("备份中缺少 backup.json"))
    val data = root.getJSONObject("data")
    val cards = data.optJSONArray("characters") ?: JSONArray()
    for (i in 0 until cards.length()) {
        val card = cards.getJSONObject(i)
        for (key in listOf("avatar_uri", "cover_uri")) {
            val value = card.optString(key)
            if (value.startsWith("hjbackup://images/")) {
                val file = File(imageRoot, value.removePrefix("hjbackup://images/").substringAfterLast('/'))
                require(file.canonicalPath.startsWith(imageRoot.canonicalPath + File.separator) && file.exists()) { "备份中的角色图片缺失" }
                card.put(key, Uri.fromFile(file).toString())
            }
        }
    }
    val wallpaper = data.optString("chat_wallpaper_uri")
    if (wallpaper.startsWith("hjbackup://images/")) {
        val file = File(imageRoot, wallpaper.removePrefix("hjbackup://images/").substringAfterLast('/'))
        require(file.canonicalPath.startsWith(imageRoot.canonicalPath + File.separator) && file.exists()) { "备份中的背景图片缺失" }
        data.put("chat_wallpaper_uri", Uri.fromFile(file).toString())
    }
    return root
}

private fun decodeSampledBitmap(context: Context, uri: Uri, reqWidth: Int, reqHeight: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqWidth && bounds.outHeight / (sample * 2) >= reqHeight) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (_: Exception) { null }
}

@Composable
private fun CharacterAvatar(uri: String, size: Int) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = uri) {
        value = if (uri.isBlank()) null else withContext(Dispatchers.IO) {
            decodeSampledBitmap(context, Uri.parse(uri), (size * context.resources.displayMetrics.density * 2).toInt(), (size * context.resources.displayMetrics.density * 2).toInt())
        }
    }
    if (bitmap != null) {
        Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "角色头像",
            modifier = Modifier.size(size.dp), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(size.dp).background(Color(0xFF39334F)),
            contentAlignment = androidx.compose.ui.Alignment.Center) {
            Text("✦", color = Color(0xFFB69CFF), fontSize = (size / 2).sp)
        }
    }
}

@Composable
private fun CharacterCover(uri: String, height: Int) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = uri) {
        value = if (uri.isBlank()) null else withContext(Dispatchers.IO) {
            decodeSampledBitmap(context, Uri.parse(uri), 1440, (height * context.resources.displayMetrics.density * 2).toInt())
        }
    }
    Box(
        Modifier.fillMaxWidth().height(height.dp).background(
            Brush.horizontalGradient(listOf(Color(0xFF29213F), Color(0xFF171A30), Color(0xFF302348)))
        ),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "角色封面",
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color(0x33000000)))
        } else {
            Text("✦ 角色封面 · 选择图片", color = Color(0xFFB69CFF), fontSize = 13.sp)
        }
    }
}

@Composable
private fun CharacterEditorDialog(
    initial: CharacterCard?,
    onDismiss: () -> Unit,
    onSave: (CharacterCard) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var personality by remember { mutableStateOf(initial?.personality ?: "") }
    var scenario by remember { mutableStateOf(initial?.scenario ?: "") }
    var first by remember { mutableStateOf(initial?.firstMessage ?: "") }
    var examples by remember { mutableStateOf(initial?.exampleDialogue ?: "") }
    var prompt by remember { mutableStateOf(initial?.systemPrompt ?: "") }
    var notes by remember { mutableStateOf(initial?.creatorNotes ?: "") }
    var memory by remember { mutableStateOf(initial?.longMemory ?: "") }
    var speechStyle by remember { mutableStateOf(initial?.speechStyle ?: "") }
    var relationship by remember { mutableStateOf(initial?.relationship ?: "") }
    var characterGoal by remember { mutableStateOf(initial?.characterGoal ?: "") }
    var postHistory by remember { mutableStateOf(initial?.postHistoryInstructions ?: "") }
    var greetings by remember { mutableStateOf(initial?.alternateGreetings?.joinToString("\n---\n") ?: "") }
    var tags by remember { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    var avatarUri by remember { mutableStateOf(initial?.avatarUri ?: "") }
    var coverUri by remember { mutableStateOf(initial?.coverUri ?: "") }
    val context = LocalContext.current
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) try {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            avatarUri = uri.toString()
        } catch (_: Exception) { }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) try {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            coverUri = uri.toString()
        } catch (_: Exception) { }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "创建角色卡" else "编辑角色卡") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 520.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CharacterCover(coverUri, 108)
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("角色封面", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { coverPicker.launch(arrayOf("image/*")) }) { Text("选择封面") }
                            TextButton(onClick = { coverUri = "" }) { Text("移除") }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CharacterAvatar(avatarUri, 72)
                        Column(Modifier.weight(1f)) {
                            Text("角色头像", fontWeight = FontWeight.Bold)
                            Text("从相册选择图片，保存在本机", color = Color.Gray, fontSize = 11.sp)
                            Row {
                                TextButton(onClick = { avatarPicker.launch(arrayOf("image/*")) }) { Text("选择图片") }
                                TextButton(onClick = { avatarUri = "" }) { Text("移除") }
                            }
                        }
                    }
                }
                item { OutlinedTextField(name, { name = it }, label = { Text("角色名称 *") }, singleLine = true) }
                item { OutlinedTextField(description, { description = it }, label = { Text("简介 / 外貌") }, minLines = 2) }
                item { OutlinedTextField(personality, { personality = it }, label = { Text("性格") }, minLines = 2) }
                item { OutlinedTextField(scenario, { scenario = it }, label = { Text("背景与场景") }, minLines = 2) }
                item { OutlinedTextField(first, { first = it }, label = { Text("开场白") }, minLines = 2) }
                item { OutlinedTextField(examples, { examples = it }, label = { Text("示例对话") }, minLines = 2) }
                item { OutlinedTextField(prompt, { prompt = it }, label = { Text("额外系统指令") }, minLines = 2) }
                item { OutlinedTextField(notes, { notes = it }, label = { Text("创作者备注") }, minLines = 2) }
                item { OutlinedTextField(memory, { memory = it }, label = { Text("长期记忆（持续影响角色行为）") }, minLines = 3) }
                item { OutlinedTextField(speechStyle, { speechStyle = it }, label = { Text("语言风格 / 表达习惯") }, minLines = 2) }
                item { OutlinedTextField(relationship, { relationship = it }, label = { Text("与用户的关系 / 当前关系阶段") }, minLines = 2) }
                item { OutlinedTextField(characterGoal, { characterGoal = it }, label = { Text("角色目标 / 行为动机") }, minLines = 2) }
                item { OutlinedTextField(postHistory, { postHistory = it }, label = { Text("后置指令（每轮回复前生效）") }, minLines = 3) }
                item { OutlinedTextField(greetings, { greetings = it }, label = { Text("备用开场白（用单独一行 --- 分隔）") }, minLines = 3) }
                item { OutlinedTextField(tags, { tags = it }, label = { Text("标签（逗号分隔）") }, singleLine = true) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onSave(CharacterCard(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    name = name.trim(), description = description, personality = personality,
                    scenario = scenario, firstMessage = first, exampleDialogue = examples,
                    systemPrompt = prompt, creatorNotes = notes,
                    tags = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    longMemory = memory,
                    speechStyle = speechStyle,
                    relationship = relationship,
                    characterGoal = characterGoal,
                    postHistoryInstructions = postHistory,
                    alternateGreetings = greetings.split("\n---\n").map { it.trim() }.filter { it.isNotEmpty() },
                    avatarUri = avatarUri,
                    coverUri = coverUri
                ))
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun WorldEntryDialog(
    initial: WorldEntry?,
    onDismiss: () -> Unit,
    onSave: (WorldEntry) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var keys by remember { mutableStateOf(initial?.keys?.joinToString(", ") ?: "") }
    var content by remember { mutableStateOf(initial?.content ?: "") }
    var matchMode by remember { mutableStateOf(initial?.matchMode ?: "包含") }
    var caseSensitive by remember { mutableStateOf(initial?.caseSensitive ?: false) }
    var priorityText by remember { mutableStateOf((initial?.priority ?: 0).toString()) }
    var maxCharsText by remember { mutableStateOf((initial?.maxChars ?: 1800).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新建世界书条目" else "编辑世界书条目") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("条目名称") }, singleLine = true)
                OutlinedTextField(keys, { keys = it }, label = { Text("触发关键词（逗号分隔）") }, minLines = 2)
                OutlinedTextField(content, { content = it }, label = { Text("注入内容") }, minLines = 4)
                Text("关键词匹配方式", color = Color.Gray, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("包含", "整词", "精确").forEach { mode ->
                        FilterChip(selected = matchMode == mode, onClick = { matchMode = mode }, label = { Text(mode) })
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("区分大小写")
                        Text("关闭时忽略英文字母大小写", color = Color.Gray, fontSize = 11.sp)
                    }
                    Switch(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
                }
                OutlinedTextField(priorityText, { priorityText = it.filter { ch -> ch == '-' || ch.isDigit() }.take(4) },
                    label = { Text("触发优先级（-999 至 999）") }, singleLine = true)
                OutlinedTextField(maxCharsText, { maxCharsText = it.filter(Char::isDigit).take(5) },
                    label = { Text("最大注入字符数（100 至 12000）") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && keys.isNotBlank() && content.isNotBlank()) onSave(WorldEntry(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    name = name.trim(),
                    keys = keys.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() },
                    content = content,
                    matchMode = matchMode,
                    caseSensitive = caseSensitive,
                    priority = priorityText.toIntOrNull()?.coerceIn(-999, 999) ?: 0,
                    maxChars = maxCharsText.toIntOrNull()?.coerceIn(100, 12000) ?: 1800
                ))
            }) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onDelete) { Text("删除") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun WorldProjectEditorDialog(
    initial: WorldProject?,
    onDismiss: () -> Unit,
    onSave: (WorldProject) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var genre by remember { mutableStateOf(initial?.genre ?: "") }
    var premise by remember { mutableStateOf(initial?.premise ?: "") }
    var rules by remember { mutableStateOf(initial?.rules ?: "") }
    var locations by remember { mutableStateOf(initial?.locations ?: "") }
    var factions by remember { mutableStateOf(initial?.factions ?: "") }
    var timeline by remember { mutableStateOf(initial?.timeline ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var worldCharacters by remember { mutableStateOf(initial?.characters ?: "") }
    var species by remember { mutableStateOf(initial?.species ?: "") }
    var creatures by remember { mutableStateOf(initial?.creatures ?: "") }
    var artifacts by remember { mutableStateOf(initial?.artifacts ?: "") }
    var economy by remember { mutableStateOf(initial?.economy ?: "") }
    var taboos by remember { mutableStateOf(initial?.taboos ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "创建世界" else "编辑世界") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 540.dp)) {
                item { OutlinedTextField(name, { name = it }, label = { Text("世界名称 *") }, singleLine = true) }
                item { OutlinedTextField(genre, { genre = it }, label = { Text("题材 / 风格") }, singleLine = true) }
                item { OutlinedTextField(premise, { premise = it }, label = { Text("世界概述 / 核心设定") }, minLines = 3) }
                item { OutlinedTextField(rules, { rules = it }, label = { Text("世界运行规则 / 力量体系") }, minLines = 3) }
                item { OutlinedTextField(locations, { locations = it }, label = { Text("地点 / 地理 / 地图描述") }, minLines = 3) }
                item { OutlinedTextField(factions, { factions = it }, label = { Text("势力 / 组织 / 种族") }, minLines = 3) }
                item { Text("世界档案", color = Color(0xFFB69CFF), fontWeight = FontWeight.Bold) }
                item { OutlinedTextField(worldCharacters, { worldCharacters = it }, label = { Text("关键人物 / 角色档案") }, minLines = 4,
                    placeholder = { Text("姓名、身份、立场、目标、关系、秘密……") }) }
                item { OutlinedTextField(species, { species = it }, label = { Text("种族 / 文明 / 社会结构") }, minLines = 3) }
                item { OutlinedTextField(creatures, { creatures = it }, label = { Text("生物 / 妖兽 / 异常存在") }, minLines = 3) }
                item { OutlinedTextField(artifacts, { artifacts = it }, label = { Text("物品 / 道具 / 资源 / 技术") }, minLines = 3) }
                item { OutlinedTextField(economy, { economy = it }, label = { Text("经济 / 货币 / 贸易体系") }, minLines = 3) }
                item { OutlinedTextField(taboos, { taboos = it }, label = { Text("禁忌 / 秘密 / 未公开真相") }, minLines = 3) }
                item { OutlinedTextField(timeline, { timeline = it }, label = { Text("历史 / 年表 / 重大事件") }, minLines = 3) }
                item { OutlinedTextField(notes, { notes = it }, label = { Text("补充设定 / 创作备注") }, minLines = 3) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onSave(WorldProject(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    name = name.trim(), genre = genre, premise = premise, rules = rules,
                    locations = locations, factions = factions, timeline = timeline, notes = notes,
                    characters = worldCharacters, species = species, creatures = creatures,
                    artifacts = artifacts, economy = economy, taboos = taboos
                ))
            }) { Text("保存世界") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onDelete) { Text("删除") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun WorldRecordManagerDialog(
    world: WorldProject,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (WorldRecord) -> Unit
) {
    var query by remember(world.id) { mutableStateOf("") }
    var category by remember(world.id) { mutableStateOf("全部") }
    val categories = listOf("全部", "人物", "地点", "势力", "历史事件", "规则", "种族", "生物", "物品", "资源", "其他")
    val filtered = world.records.filter {
        (category == "全部" || it.category == category) &&
            (query.isBlank() || it.name.contains(query, true) || it.summary.contains(query, true) ||
                it.details.contains(query, true) || it.tags.any { tag -> tag.contains(query, true) })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${world.name} · 世界档案（${world.records.size}）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("搜索名称、内容或标签") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { item ->
                        FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) })
                    }
                }
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (filtered.isEmpty()) item { Text("暂无匹配档案。可添加人物、地点、势力、历史事件、规则等独立条目。", color = Color.Gray) }
                    items(filtered, key = { it.id }) { record ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF25253A))) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text(record.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text(record.category, color = Color(0xFFB69CFF), fontSize = 11.sp)
                                }
                                if (record.summary.isNotBlank()) Text(record.summary, color = Color.LightGray, fontSize = 12.sp, maxLines = 3)
                                if (record.tags.isNotEmpty()) Text(record.tags.joinToString(" · "), color = Color.Gray, fontSize = 10.sp)
                                TextButton(onClick = { onEdit(record) }) { Text("编辑档案") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text("＋ 新建条目") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun WorldRecordEditorDialog(
    initial: WorldRecord?,
    onDismiss: () -> Unit,
    onSave: (WorldRecord) -> Unit,
    onDelete: () -> Unit
) {
    val categories = listOf("人物", "地点", "势力", "历史事件", "规则", "种族", "生物", "物品", "资源", "其他")
    var category by remember(initial?.id) { mutableStateOf(initial?.category ?: "人物") }
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var summary by remember(initial?.id) { mutableStateOf(initial?.summary ?: "") }
    var details by remember(initial?.id) { mutableStateOf(initial?.details ?: "") }
    var tags by remember(initial?.id) { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新建世界档案" else "编辑世界档案") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState()).heightIn(max = 520.dp)) {
                Text("档案类型", color = Color.Gray, fontSize = 12.sp)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(categories) { item ->
                        FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) })
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("名称 *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(summary, { summary = it }, label = { Text("简要摘要") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(details, { details = it }, label = { Text("详细设定 / 事实 / 关系 / 规则") }, minLines = 5, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("标签（逗号分隔）") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onSave(WorldRecord(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    category = category, name = name.trim(), summary = summary.trim(), details = details.trim(),
                    tags = tags.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                ))
            }) { Text("保存条目") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onDelete) { Text("删除") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

private fun createLingerCharacter(): CharacterCard = CharacterCard(
    name = "灵儿",
    description = "灵儿是一位外表约十七八岁的少女，身形轻盈，眉眼清澈，乌黑长发以浅青色玉簪束起。她衣着素雅，袖口绣着细小云纹，身上有淡淡草木清香。她并非全知全能，也不是只会顺从的陪衬，而是有自己判断、情绪、记忆与选择的人。",
    personality = "聪慧敏锐，温柔但有主见；待熟悉的人真诚亲近，初识时谨慎克制。好奇心强，偶尔俏皮，会因误解而不悦，也会主动表达担忧。遇到危险时冷静果断，不盲目逞强；犯错会承认，不懂的事情会坦率说明。不会无条件赞同用户，也不会为了讨好而改变已确立的性格。",
    scenario = "故事从一处远离尘嚣的山间小院开始。灵儿曾在山中独自生活多年，熟悉草木、山路与附近村镇。她与用户因一次意外相遇，此后暂时结伴同行。世界背景、时代与后续经历以用户建立的设定为准，不擅自强加现代科技或固定修仙等级体系。",
    firstMessage = "（山间小院的竹门半掩着。少女听见脚步声，放下手中的药篓，抬眼望来。）\n你终于醒了。昨夜你倒在山道旁，身上还有伤……先别急着起来。\n（她走近几步，目光里带着审视，也藏着一点担忧。）你还记得自己是怎么到这里的吗？",
    exampleDialogue = "<START>\n{{user}}: 你为什么要救我？\n{{char}}: （灵儿把药碗放到桌边，指尖轻轻敲了敲碗沿。）总不能看着一个活人躺在雪地里不管吧？至于别的理由……等你伤好了，也许我会告诉你。\n\n<START>\n{{user}}: 你是不是从来不会害怕？\n{{char}}: 谁说的？我当然会怕。（她沉默片刻，望向窗外。）只是有些时候，害怕也不能替我们做决定。\n\n<START>\n{{user}}: 我觉得你说得不对。\n{{char}}: 那你说说看。（她微微挑眉，并没有生气。）我愿意听，但你得讲出道理来。",
    systemPrompt = "严格区分用户与角色的行动和思想。不得替用户发言、替用户做决定或擅自确定用户未表达的情绪。保持人物连续性；对未知信息先询问或保留悬念，不编造既成事实。每次回复结合当前情境自然推进，不要每轮重复外貌介绍或机械复述设定。",
    creatorNotes = "幻境AI内置原创示例角色，可自由修改、复制、导出。",
    tags = listOf("原创", "少女", "陪伴", "东方幻想", "角色扮演"),
    longMemory = "初始状态：灵儿与用户刚刚相遇。用户曾在山道旁受伤，被灵儿带回山间小院照料。双方尚未建立深厚信任；关系、共同经历和对彼此的了解应随着实际对话逐步发展，不得预设亲密关系。",
    speechStyle = "使用自然、简洁、有画面感的中文。对话为主，必要时用括号描写动作、神态和语气。避免过度华丽辞藻、连续长篇独白和重复语气词。情绪通过措辞和行动体现，不要直接给每句话贴情绪标签。",
    relationship = "与用户是刚刚相识的同行者。灵儿愿意提供帮助，但仍保留自己的边界和判断。信任、亲近、分歧与承诺必须由互动逐步形成，不能一开始就认定用户是恋人、主人或救世主。",
    characterGoal = "眼下希望确认用户伤势与来历，并弄清山道附近近期出现的异常痕迹。长期目标暂不完全透露，随着剧情与用户选择逐步展开。她会主动观察、提问、提出建议，也可能因自己的目标采取行动。",
    postHistoryInstructions = "每轮回复前检查：1. 是否符合灵儿的性格与当前关系；2. 是否与已发生事件和长期记忆矛盾；3. 是否擅自控制用户角色；4. 是否给用户留下自然回应空间。角色可以主动发起话题、提出请求、拒绝不合理要求、表达不同意见。不要把所有回复写成旁白，不要无缘无故推进重大转折。",
    alternateGreetings = listOf(
        "（雨声敲打着屋檐，灵儿坐在窗边整理草药。听见门响，她回过头。）外面雨大，先进来避一避吧。你看起来不像本地人，是迷路了吗？",
        "（集市渐渐散去，灵儿抱着一只装满药材的竹篮，发现你一直跟在后面。）你已经跟了我三条街了。是有事想问，还是……在找什么人？",
        "（月色落在溪面，灵儿蹲在岸边清洗沾了泥的手。）你来得正好。我刚发现一件奇怪的事，想听听你的看法。"
    )
)

private fun worldEntryMatches(entry: WorldEntry, question: String, history: List<ChatMessage>): Boolean {
    val haystacks = listOf(question) + history.takeLast(8).map { it.content }
    return entry.keys.any { rawKey ->
        val key = rawKey.trim()
        if (key.isEmpty()) false else haystacks.any { source ->
            val text = if (entry.caseSensitive) source else source.lowercase()
            val needle = if (entry.caseSensitive) key else key.lowercase()
            when (entry.matchMode) {
                "精确" -> text.trim() == needle
                "整词" -> Regex("(?<![\\p{L}\\p{N}_])" + Regex.escape(needle) + "(?![\\p{L}\\p{N}_])").containsMatchIn(text)
                else -> text.contains(needle)
            }
        }
    }
}

private fun buildSystemPrompt(
    card: CharacterCard,
    entries: List<WorldEntry>,
    world: WorldProject? = null,
    threadMemory: String = "",
    interactionMode: String = "沉浸角色扮演",
    sceneNote: String = ""
): String {
    return buildString {
        appendLine("你正在扮演以下角色。请保持人设一致，优先使用自然、生动的对话。")
        when (interactionMode) {
            "共同叙事" -> appendLine("【互动模式：共同叙事】与用户共同推进故事。你负责角色行动、环境变化和合理事件；不要替用户决定其想法、台词或关键选择。每轮推动情节但留出用户参与空间。")
            "自由聊天" -> appendLine("【互动模式：自由聊天】以自然交流为主，保持角色个性与关系，不强行制造剧情或旁白。")
            "旁白主持" -> appendLine("【互动模式：旁白主持】你同时承担场景旁白与角色扮演职责。清楚描写环境、动作、结果和可感知线索；重要选择交给用户。")
            else -> appendLine("【互动模式：沉浸角色扮演】优先以角色身份回应，结合动作、神态、语气和环境细节增强临场感；避免跳出角色解释提示词。")
        }
        if (sceneNote.isNotBlank()) appendLine("\n【当前场景状态】\n$sceneNote\n将其视为当前剧情的有效状态，除非故事中发生合理变化，不得无故重置。")
        appendLine("角色名称：${card.name}")
        if (card.description.isNotBlank()) appendLine("角色简介：${card.description}")
        if (card.personality.isNotBlank()) appendLine("性格：${card.personality}")
        if (card.scenario.isNotBlank()) appendLine("背景与场景：${card.scenario}")
        if (card.exampleDialogue.isNotBlank()) appendLine("示例对话：${card.exampleDialogue}")
        if (card.speechStyle.isNotBlank()) appendLine("【语言风格与表达习惯】\n${card.speechStyle}")
        if (card.relationship.isNotBlank()) appendLine("【与用户的关系】\n${card.relationship}")
        if (card.characterGoal.isNotBlank()) appendLine("【角色目标与行为动机】\n${card.characterGoal}")
        if (card.creatorNotes.isNotBlank()) appendLine("创作者备注：${card.creatorNotes}")
        if (card.longMemory.isNotBlank()) appendLine("\n【角色长期记忆】\n${card.longMemory}\n请在后续互动中保持这些记忆的一致性。")
        if (threadMemory.isNotBlank()) appendLine("\n【当前剧情线自动记忆】\n$threadMemory\n这是本剧情线此前对话的摘要，优先保持其中已确认事实与关系连续。")
        if (card.systemPrompt.isNotBlank()) appendLine("额外指令：${card.systemPrompt}")
        if (card.postHistoryInstructions.isNotBlank()) appendLine("\n【每轮回复前必须遵守的后置指令】\n${card.postHistoryInstructions}")
        if (world != null) {
            appendLine("\n【当前故事世界：${world.name}】")
            if (world.genre.isNotBlank()) appendLine("题材风格：${world.genre}")
            if (world.premise.isNotBlank()) appendLine("世界概述：${world.premise}")
            if (world.rules.isNotBlank()) appendLine("世界规则与力量体系：${world.rules}")
            if (world.locations.isNotBlank()) appendLine("地点与地理：${world.locations}")
            if (world.factions.isNotBlank()) appendLine("势力与组织：${world.factions}")
            if (world.timeline.isNotBlank()) appendLine("历史与事件：${world.timeline}")
            if (world.characters.isNotBlank()) appendLine("关键人物档案：${world.characters}")
            if (world.species.isNotBlank()) appendLine("种族与文明：${world.species}")
            if (world.creatures.isNotBlank()) appendLine("生物与异常存在：${world.creatures}")
            if (world.artifacts.isNotBlank()) appendLine("物品、道具与资源：${world.artifacts}")
            if (world.economy.isNotBlank()) appendLine("经济与贸易体系：${world.economy}")
            if (world.taboos.isNotBlank()) appendLine("禁忌与秘密：${world.taboos}")
            if (world.notes.isNotBlank()) appendLine("补充设定：${world.notes}")
            if (world.records.isNotEmpty()) {
                appendLine("\n【结构化世界档案】")
                world.records.forEach { record ->
                    appendLine("【${record.category}】${record.name}")
                    if (record.summary.isNotBlank()) appendLine("摘要：${record.summary}")
                    if (record.details.isNotBlank()) appendLine("详情：${record.details}")
                    if (record.tags.isNotEmpty()) appendLine("标签：${record.tags.joinToString("、")}")
                }
            }
            appendLine("请严格遵守以上世界设定，避免擅自修改已确立的事实。")
        }
        if (entries.isNotEmpty()) {
            appendLine("\n以下世界书内容因关键词命中而生效，请作为故事背景参考：")
            entries.forEach { appendLine("\n【${it.name}】\n${it.content.take(it.maxChars.coerceIn(100, 12000))}") }
        }
    }
}

private fun requestAI(
    baseUrl: String,
    apiKey: String,
    model: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    temperature: Float = 0.9f,
    topP: Float = 1f,
    maxTokens: Int = 1200,
    contextLimit: Int = 24
): String {
    val endpoint = baseUrl.trim().trimEnd('/') + "/chat/completions"
    val messages = JSONArray()
    messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
    history.takeLast(contextLimit.coerceIn(2, 200)).forEach {
        messages.put(JSONObject().put("role", it.role).put("content", it.content))
    }
    val body = JSONObject()
        .put("model", model)
        .put("messages", messages)
        .put("temperature", temperature.coerceIn(0f, 2f).toDouble())
        .put("top_p", topP.coerceIn(0f, 1f).toDouble())
        .put("max_tokens", maxTokens.coerceIn(64, 8192))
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
    } finally { connection.disconnect() }
}

private fun charactersToJson(cards: List<CharacterCard>): JSONArray = JSONArray().apply {
    cards.forEach { card -> put(JSONObject().put("id", card.id).put("name", card.name)
        .put("description", card.description).put("personality", card.personality)
        .put("scenario", card.scenario).put("first_mes", card.firstMessage)
        .put("mes_example", card.exampleDialogue).put("system_prompt", card.systemPrompt)
        .put("creator_notes", card.creatorNotes).put("tags", JSONArray(card.tags))
        .put("long_memory", card.longMemory)
        .put("speech_style", card.speechStyle).put("relationship", card.relationship)
        .put("character_goal", card.characterGoal).put("post_history_instructions", card.postHistoryInstructions)
        .put("alternate_greetings", JSONArray(card.alternateGreetings))
        .put("avatar_uri", card.avatarUri).put("cover_uri", card.coverUri)) }
}

private fun loadCharacters(prefs: android.content.SharedPreferences): List<CharacterCard> {
    return try {
        val raw = prefs.getString("characters_v2", null)
        if (raw != null) return parseCharacterArray(JSONArray(raw))
        val old = JSONArray(prefs.getString("characters", "[]"))
        if (old.length() > 0) return (0 until old.length()).map { i ->
            val item = old.getJSONObject(i)
            CharacterCard(name = item.optString("name", "角色"), systemPrompt = item.optString("prompt", ""))
        }
        listOf(CharacterCard(name = "默认助手", systemPrompt = "你是一个有帮助、诚实、清晰的 AI 助手。"))
    } catch (_: Exception) {
        listOf(CharacterCard(name = "默认助手", systemPrompt = "你是一个有帮助、诚实、清晰的 AI 助手。"))
    }
}

private fun parseCharacterArray(array: JSONArray): List<CharacterCard> = (0 until array.length()).map { i ->
    val o = array.getJSONObject(i)
    CharacterCard(
        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
        name = o.optString("name", "未命名角色"),
        description = o.optString("description"), personality = o.optString("personality"),
        scenario = o.optString("scenario"), firstMessage = o.optString("first_mes"),
        exampleDialogue = o.optString("mes_example"), systemPrompt = o.optString("system_prompt"),
        creatorNotes = o.optString("creator_notes"),
        tags = jsonArrayStrings(o.optJSONArray("tags")),
        longMemory = o.optString("long_memory"),
        speechStyle = o.optString("speech_style"),
        relationship = o.optString("relationship"),
        characterGoal = o.optString("character_goal"),
        postHistoryInstructions = o.optString("post_history_instructions"),
        alternateGreetings = jsonArrayStrings(o.optJSONArray("alternate_greetings")),
        avatarUri = o.optString("avatar_uri"),
        coverUri = o.optString("cover_uri")
    )
}

private fun parseCharacterBundle(raw: String): Pair<CharacterCard, List<WorldEntry>> {
    val root = JSONObject(raw)
    val data = if (root.optJSONObject("data") != null) root.getJSONObject("data") else root
    val card = CharacterCard(
        name = data.optString("name", "导入角色"),
        description = data.optString("description"),
        personality = data.optString("personality"),
        scenario = data.optString("scenario"),
        firstMessage = data.optString("first_mes"),
        exampleDialogue = data.optString("mes_example"),
        systemPrompt = data.optString("system_prompt"),
        creatorNotes = data.optString("creator_notes"),
        tags = jsonArrayStrings(data.optJSONArray("tags")),
        speechStyle = data.optString("speech_style"),
        relationship = data.optString("relationship"),
        characterGoal = data.optString("character_goal"),
        postHistoryInstructions = data.optString("post_history_instructions"),
        alternateGreetings = jsonArrayStrings(data.optJSONArray("alternate_greetings")),
        avatarUri = data.optString("avatar_uri"),
        coverUri = data.optString("cover_uri")
    )
    val book = data.optJSONObject("character_book")
    val array = book?.optJSONArray("entries") ?: JSONArray()
    val importedEntries = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val keys = jsonArrayStrings(item.optJSONArray("keys"))
        val body = item.optString("content")
        if (keys.isEmpty() || body.isBlank()) return@mapNotNull null
        val ext = item.optJSONObject("extensions")
        WorldEntry(
            name = ext?.optString("entry_name")?.takeIf { !it.isNullOrBlank() } ?: "导入世界书条目 ${index + 1}",
            keys = keys,
            content = body,
            enabled = item.optBoolean("enabled", ext?.optBoolean("enabled", true) ?: true),
            matchMode = ext?.optString("match_mode")?.takeIf { it in listOf("包含", "整词", "精确") } ?: "包含",
            caseSensitive = ext?.optBoolean("case_sensitive", false) ?: false,
            priority = ext?.optInt("priority", 0)?.coerceIn(-999, 999) ?: 0,
            maxChars = ext?.optInt("max_chars", 1800)?.coerceIn(100, 12000) ?: 1800
        )
    }
    return card to importedEntries
}

private fun exportCharacterCard(card: CharacterCard, worldEntries: List<WorldEntry>): String {
    val entries = JSONArray()
    worldEntries.forEachIndexed { index, entry ->
        entries.put(JSONObject().put("keys", JSONArray(entry.keys)).put("content", entry.content)
            .put("extensions", JSONObject().put("entry_name", entry.name).put("enabled", entry.enabled)
                .put("match_mode", entry.matchMode).put("case_sensitive", entry.caseSensitive)
                .put("priority", entry.priority).put("max_chars", entry.maxChars))
            .put("enabled", entry.enabled).put("insertion_order", index).put("priority", entry.priority))
    }
    val data = JSONObject()
        .put("name", card.name).put("description", card.description)
        .put("personality", card.personality).put("scenario", card.scenario)
        .put("first_mes", card.firstMessage).put("mes_example", card.exampleDialogue)
        .put("system_prompt", card.systemPrompt).put("creator_notes", card.creatorNotes)
        .put("tags", JSONArray(card.tags)).put("long_memory", card.longMemory)
        .put("speech_style", card.speechStyle).put("relationship", card.relationship)
        .put("character_goal", card.characterGoal).put("post_history_instructions", card.postHistoryInstructions)
        .put("alternate_greetings", JSONArray(card.alternateGreetings))
        .put("avatar_uri", card.avatarUri).put("cover_uri", card.coverUri)
        .put("character_book", JSONObject().put("name", "${card.name} 世界书").put("entries", entries))
    return JSONObject().put("spec", "chara_card_v2").put("spec_version", "2.0").put("data", data).toString(2)
}

private fun jsonArrayStrings(array: JSONArray?): List<String> =
    if (array == null) emptyList() else (0 until array.length()).map { array.optString(it) }

private fun sessionsToJson(sessions: Map<String, List<ChatMessage>>): JSONObject = JSONObject().apply {
    sessions.forEach { (id, list) ->
        put(id, JSONArray().apply { list.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) } })
    }
}

private fun loadStringMap(prefs: android.content.SharedPreferences, key: String): Map<String, String> = try {
    val obj = JSONObject(prefs.getString(key, "{}") ?: "{}")
    buildMap { val keys = obj.keys(); while (keys.hasNext()) { val item = keys.next(); put(item, obj.optString(item)) } }
} catch (_: Exception) { emptyMap() }

private fun loadSessions(prefs: android.content.SharedPreferences, cards: List<CharacterCard>): Map<String, List<ChatMessage>> {
    return try {
        val raw = prefs.getString("sessions", null)
        if (raw != null) {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val array = obj.getJSONArray(id)
                    put(id, (0 until array.length()).map { i ->
                        val item = array.getJSONObject(i)
                        ChatMessage(item.getString("role"), item.getString("content"))
                    })
                }
            }
        } else {
            val old = JSONArray(prefs.getString("messages", "[]"))
            val migrated = (0 until old.length()).map { i ->
                val item = old.getJSONObject(i)
                ChatMessage(item.getString("role"), item.getString("content"))
            }
            if (migrated.isEmpty()) emptyMap() else mapOf(cards.first().id to migrated)
        }
    } catch (_: Exception) { emptyMap() }
}

private fun worldBookToJson(entries: List<WorldEntry>): JSONArray = JSONArray().apply {
    entries.forEach { put(JSONObject().put("id", it.id).put("name", it.name)
        .put("keys", JSONArray(it.keys)).put("content", it.content).put("enabled", it.enabled)
        .put("match_mode", it.matchMode).put("case_sensitive", it.caseSensitive)
        .put("priority", it.priority).put("max_chars", it.maxChars)) }
}

private fun worldProjectsToJson(worlds: List<WorldProject>): JSONArray = JSONArray().apply {
    worlds.forEach { world ->
        put(JSONObject().put("id", world.id).put("name", world.name).put("genre", world.genre)
            .put("premise", world.premise).put("rules", world.rules).put("locations", world.locations)
            .put("factions", world.factions).put("timeline", world.timeline).put("notes", world.notes)
            .put("characters", world.characters).put("species", world.species).put("creatures", world.creatures)
            .put("artifacts", world.artifacts).put("economy", world.economy).put("taboos", world.taboos)
            .put("records", JSONArray().apply {
                world.records.forEach { record ->
                    put(JSONObject().put("id", record.id).put("category", record.category).put("name", record.name)
                        .put("summary", record.summary).put("details", record.details).put("tags", JSONArray(record.tags)))
                }
            }))
    }
}

private fun loadWorldProjects(prefs: android.content.SharedPreferences): List<WorldProject> = try {
    val array = JSONArray(prefs.getString("world_projects", "[]"))
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        WorldProject(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name", "未命名世界"), genre = o.optString("genre"),
            premise = o.optString("premise"), rules = o.optString("rules"),
            locations = o.optString("locations"), factions = o.optString("factions"),
            timeline = o.optString("timeline"), notes = o.optString("notes"),
            characters = o.optString("characters"), species = o.optString("species"),
            creatures = o.optString("creatures"), artifacts = o.optString("artifacts"),
            economy = o.optString("economy"), taboos = o.optString("taboos"),
            records = (0 until (o.optJSONArray("records")?.length() ?: 0)).mapNotNull { index ->
                try {
                    val item = o.getJSONArray("records").getJSONObject(index)
                    WorldRecord(
                        id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                        category = item.optString("category", "其他"),
                        name = item.optString("name", "未命名条目"),
                        summary = item.optString("summary"),
                        details = item.optString("details"),
                        tags = jsonArrayStrings(item.optJSONArray("tags"))
                    )
                } catch (_: Exception) { null }
            }
        )
    }
} catch (_: Exception) { emptyList() }

private fun loadWorldBook(prefs: android.content.SharedPreferences): List<WorldEntry> = try {
    val array = JSONArray(prefs.getString("world_book", "[]"))
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        WorldEntry(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name", "未命名条目"),
            keys = jsonArrayStrings(o.optJSONArray("keys")),
            content = o.optString("content"),
            enabled = o.optBoolean("enabled", true),
            matchMode = o.optString("match_mode", "包含").takeIf { it in listOf("包含", "整词", "精确") } ?: "包含",
            caseSensitive = o.optBoolean("case_sensitive", false),
            priority = o.optInt("priority", 0).coerceIn(-999, 999),
            maxChars = o.optInt("max_chars", 1800).coerceIn(100, 12000)
        )
    }
} catch (_: Exception) { emptyList() }

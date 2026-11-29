package com.vexa.ai

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vexa.ai.office.VexaOfficeExporter
import com.vexa.ai.ui.GenerationController
import com.vexa.ai.ui.ProThinkingAnimationBubble
import com.vexa.ai.ui.SendOrPauseButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(
    val role: String,
    val content: String,
    val docType: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Color(0xFF4F8EF7),
                        background = Color(0xFF0F1117),
                        surface = Color(0xFF181B24),
                        surfaceVariant = Color(0xFF232734),
                        onBackground = Color(0xFFF2F4F8),
                        onSurface = Color(0xFFF2F4F8),
                        onSurfaceVariant = Color(0xFFB8C0D0)
                    )
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        VexaChatScreen()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VexaChatScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var workerUrl by remember { mutableStateOf("https://wolf-ai.amirmahdiakhgari1390.workers.dev") }
    var showSettings by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }
    var statusLabel by remember { mutableStateOf("در حال پردازش...") }
    var attachedFileName by remember { mutableStateOf<String?>(null) }

    val messages = remember {
        mutableStateListOf(
            ChatMessage(
                role = "assistant",
                content = "سلام! من Vexa AI هستم. هر سؤالی دارید بپرسید یا درخواست ساخت پاورپوینت، ورد، اکسل و جست‌وجوی وب بدهید."
            )
        )
    }

    val controller = remember {
        GenerationController(scope) { running ->
            isGenerating = running
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedFileName = uri.lastPathSegment ?: "فایل انتخاب‌شده"
            Toast.makeText(context, "فایل پیوست شد: $attachedFileName", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(messages.size, isGenerating) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Vexa AI", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("نسخه کامل متصل به Wolf AI", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    TextButton(onClick = { showSettings = !showSettings }) {
                        Text("تنظیم سرور")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (showSettings) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("آدرس Cloudflare Worker:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = workerUrl,
                            onValueChange = { workerUrl = it.trim() },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(messages) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.Start else Arrangement.End
                    ) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = msg.content,
                                    color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp
                                )

                                if (!isUser && msg.content.length > 40) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AssistChip(
                                            onClick = {
                                                val f = VexaOfficeExporter.createPptx(context, "Vexa Presentation", msg.content)
                                                VexaOfficeExporter.shareFile(context, f, "application/vnd.openxmlformats-officedocument.presentationml.presentation")
                                            },
                                            label = { Text("PPTX", fontSize = 11.sp) },
                                            leadingIcon = { Icon(Icons.Default.Slideshow, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        )
                                        AssistChip(
                                            onClick = {
                                                val f = VexaOfficeExporter.createDocx(context, "Vexa Document", msg.content)
                                                VexaOfficeExporter.shareFile(context, f, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                                            },
                                            label = { Text("DOCX", fontSize = 11.sp) },
                                            leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        )
                                        AssistChip(
                                            onClick = {
                                                val f = VexaOfficeExporter.createXlsx(context, "Vexa Sheet", msg.content)
                                                VexaOfficeExporter.shareFile(context, f, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                                            },
                                            label = { Text("XLSX", fontSize = 11.sp) },
                                            leadingIcon = { Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isGenerating) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            ProThinkingAnimationBubble(statusLabel = statusLabel)
                        }
                    }
                }
            }

            if (attachedFileName != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("پیوست: $attachedFileName", fontSize = 12.sp)
                    TextButton(onClick = { attachedFileName = null }) {
                        Text("حذف", fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { filePicker.launch("*/*") }) {
                    Icon(Icons.Default.AttachFile, contentDescription = "پیوست فایل")
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("پیام خود را بنویسید...", fontSize = 14.sp) },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    shape = RoundedCornerShape(22.dp)
                )

                Spacer(modifier = Modifier.width(6.dp))

                SendOrPauseButton(
                    isGenerating = isGenerating,
                    onSendClick = {
                        val prompt = inputText.trim()
                        if (prompt.isEmpty()) return@SendOrPauseButton
                        inputText = ""
                        messages.add(ChatMessage("user", prompt))
                        statusLabel = if (prompt.contains("جستجو") || prompt.contains("قیمت") || prompt.contains("خبر")) {
                            "در حال جست‌وجوی عمیق..."
                        } else {
                            "در حال پاسخ‌گویی..."
                        }

                        val historySnapshot = messages.toList()
                        controller.startTask {
                            val reply = queryWorker(workerUrl, historySnapshot)
                            messages.add(ChatMessage("assistant", reply))
                        }
                    },
                    onPauseClick = {
                        controller.stopOnly()
                    }
                )
            }
        }
    }
}

private suspend fun queryWorker(endpointUrl: String, history: List<ChatMessage>): String =
    withContext(Dispatchers.IO) {
        try {
            val url = URL(endpointUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 35000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            val arr = JSONArray()
            history.takeLast(12).forEach { m ->
                arr.put(JSONObject().apply {
                    put("role", m.role)
                    put("content", m.content)
                })
            }

            val payload = JSONObject().apply {
                put("messages", arr)
            }.toString()

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                return@withContext "خطا در ارتباط با سرور ($code): $raw"
            }

            val json = JSONObject(raw)
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val msg = choices.getJSONObject(0).optJSONObject("message")
                val content = msg?.optString("content").orEmpty().trim()
                if (content.isNotEmpty()) return@withContext content
            }
            raw.ifBlank { "پاسخی از سرور دریافت نشد." }
        } catch (e: Exception) {
            "خطای شبکه: ${e.localizedMessage ?: "نامشخص"}"
        }
    }

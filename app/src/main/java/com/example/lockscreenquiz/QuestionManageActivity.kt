package com.example.lockscreenquiz

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class QuestionManageActivity : ComponentActivity() {
    private lateinit var repository: QuizRepository
    private var importText by mutableStateOf("")
    private var preview by mutableStateOf<QuestionImport.Preview?>(null)
    private var listTick by mutableIntStateOf(0)

    private val openJson = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        readJson(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = QuizRepository(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ManageScreen(
                    repository = repository,
                    importText = importText,
                    onImportText = {
                        importText = it
                        preview = null
                    },
                    preview = preview,
                    onReview = { reviewImport(importText) },
                    onPickFile = { openJson.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onCommitImport = { commitImport() },
                    listTick = listTick,
                    onAdded = { listTick++ },
                    onDelete = { id ->
                        repository.deleteUserQuestion(id)
                        listTick++
                        toast("문제를 삭제했습니다.")
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    private fun readJson(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (e: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            toast("파일을 읽지 못했습니다.")
            return
        }
        importText = text
        reviewImport(text)
        toast("파일을 불러왔습니다. 아래 결과를 확인해 주세요.")
    }

    private fun reviewImport(raw: String) {
        repository.reloadQuestions()
        preview = repository.previewImport(raw)
    }

    private fun commitImport() {
        val adding = preview?.toAdd.orEmpty()
        if (adding.isEmpty()) {
            toast("추가할 문제가 없습니다.")
            return
        }
        repository.addUserQuestions(adding)
        listTick++
        preview = null
        importText = ""
        toast("${adding.size}문항을 추가했습니다. 잠금화면 퀴즈에도 나옵니다.")
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ManageScreen(
    repository: QuizRepository,
    importText: String,
    onImportText: (String) -> Unit,
    preview: QuestionImport.Preview?,
    onReview: () -> Unit,
    onPickFile: () -> Unit,
    onCommitImport: () -> Unit,
    listTick: Int,
    onAdded: () -> Unit,
    onDelete: (Int) -> Unit,
    onClose: () -> Unit
) {
    var mode by remember { mutableStateOf("import") }
    val userQuestions = remember(listTick) { repository.getUserQuestions() }
    var pendingDelete by remember { mutableStateOf<Question?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("문제 추가", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onClose) { Text("닫기") }
        }
        Text(
            "직접 추가한 문제는 앱을 업데이트해도 남고, 기본 문제와 함께 잠금화면에 나옵니다.",
            color = Color(0xFFB0BEC5),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("가져오기", mode == "import") { mode = "import" }
            ModeChip("직접 입력", mode == "form") { mode = "form" }
            ModeChip("목록 ${userQuestions.size}", mode == "list") { mode = "list" }
        }
        Spacer(Modifier.height(12.dp))
        when (mode) {
            "form" -> AddForm(
                repository = repository,
                modifier = Modifier.weight(1f),
                onAdded = {
                    onAdded()
                    mode = "list"
                }
            )
            "list" -> QuestionList(
                questions = userQuestions,
                modifier = Modifier.weight(1f),
                onDelete = { pendingDelete = it }
            )
            else -> ImportPane(
                text = importText,
                onText = onImportText,
                preview = preview,
                onReview = onReview,
                onPickFile = onPickFile,
                onCommit = onCommitImport,
                modifier = Modifier.weight(1f)
            )
        }
    }

    val deleting = pendingDelete
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("이 문제를 삭제할까요?") },
            text = { Text("#${deleting.id} 는 잠금화면 출제에서도 빠집니다. 그 번호의 오답 기록은 그대로 둡니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(deleting.id)
                    pendingDelete = null
                }) { Text("삭제") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun ImportPane(
    text: String,
    onText: (String) -> Unit,
    preview: QuestionImport.Preview?,
    onReview: () -> Unit,
    onPickFile: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier
) {
    Column(modifier = modifier.verticalScroll(rememberScrollState()).imePadding()) {
        Text(
            "regulation-study-app에서 내보낸 JSON을 붙여 넣거나 .json 파일을 선택합니다. 문제 객체 하나 또는 배열을 받습니다.",
            color = Color(0xFFB0BEC5),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.fillMaxWidth().height(180.dp),
            label = { Text("JSON") },
            placeholder = { Text("[{ \"id\": 201, \"question\": \"...\", \"options\": [\"가\", \"나\"], \"answer\": 0, \"explanation\": \"...\" }]") }
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPickFile, modifier = Modifier.weight(1f)) { Text("파일 선택") }
            Button(onClick = onReview, modifier = Modifier.weight(1f)) { Text("검토") }
        }
        if (preview != null) {
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E))) {
                Column(Modifier.padding(14.dp)) {
                    preview.summaryLines().forEach { line ->
                        Text(line, color = Color.White, fontSize = 14.sp)
                    }
                    preview.errors.forEach { line ->
                        Spacer(Modifier.height(4.dp))
                        Text("• $line", color = Color(0xFFEF9A9A), fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onCommit,
                enabled = preview.toAdd.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (preview.toAdd.isEmpty()) "추가할 문제가 없습니다" else "${preview.toAdd.size}문항 추가")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AddForm(
    repository: QuizRepository,
    modifier: Modifier,
    onAdded: () -> Unit
) {
    var question by remember { mutableStateOf("") }
    var option1 by remember { mutableStateOf("") }
    var option2 by remember { mutableStateOf("") }
    var option3 by remember { mutableStateOf("") }
    var option4 by remember { mutableStateOf("") }
    var answer by remember { mutableIntStateOf(0) }
    var explanation by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var core by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val nextId = repository.nextUserQuestionId()

    Column(modifier = modifier.verticalScroll(rememberScrollState()).imePadding()) {
        Text("새 번호 #$nextId", color = Color(0xFF90CAF9), fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Field("지문", question) { question = it }
        Field("1번 보기", option1) { option1 = it }
        Field("2번 보기", option2) { option2 = it }
        Field("3번 보기", option3) { option3 = it }
        Field("4번 보기", option4) { option4 = it }
        Text("정답", color = Color(0xFFB0BEC5), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..3).forEach { index ->
                FilterChip(
                    selected = answer == index,
                    onClick = { answer = index },
                    label = { Text("${index + 1}번") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Field("해설", explanation) { explanation = it }
        Field("과목 (선택)", subject) { subject = it }
        Field("출처 (선택)", source) { source = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("핵심 빈출", color = Color.White, modifier = Modifier.weight(1f))
            Switch(checked = core, onCheckedChange = { core = it })
        }
        if (error != null) {
            Text(error!!, color = Color(0xFFEF9A9A), fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                val options = listOf(option1, option2, option3, option4).map { it.trim() }
                when {
                    question.trim().isEmpty() -> error = "지문을 입력해 주세요."
                    options.any { it.isEmpty() } -> error = "보기 4개를 모두 입력해 주세요."
                    else -> {
                        val id = repository.nextUserQuestionId()
                        repository.addUserQuestion(
                            Question(
                                id = id,
                                question = question.trim(),
                                options = options,
                                answer = answer,
                                explanation = explanation.trim(),
                                subject = subject.trim().ifEmpty { null },
                                source = source.trim().ifEmpty { null },
                                core = core
                            )
                        )
                        error = null
                        question = ""
                        option1 = ""
                        option2 = ""
                        option3 = ""
                        option4 = ""
                        explanation = ""
                        onAdded()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("이 문제 저장") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Field(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun QuestionList(
    questions: List<Question>,
    modifier: Modifier,
    onDelete: (Question) -> Unit
) {
    if (questions.isEmpty()) {
        Text(
            "아직 직접 추가한 문제가 없습니다. 가져오기나 직접 입력으로 넣어 주세요.",
            color = Color(0xFFB0BEC5),
            modifier = modifier
        )
        return
    }
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(questions, key = { it.id }) { question ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E))) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "#${question.id}" + (question.subject?.let { " · $it" } ?: "") + if (question.core) " · 핵심" else "",
                        color = Color(0xFF90CAF9),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(question.question, color = Color.White, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { onDelete(question) }) {
                        Text("삭제", color = Color(0xFFEF9A9A))
                    }
                }
            }
        }
    }
}

package com.example.lockscreenquiz

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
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
    private var loading by mutableStateOf(false)
    private var statusNote by mutableStateOf<String?>(null)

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
                    onDownload = { download(it) },
                    loading = loading,
                    statusNote = statusNote,
                    listTick = listTick,
                    onAdded = { listTick++ },
                    onDelete = { id ->
                        repository.deleteUserQuestion(id)
                        listTick++
                        toast("문제를 삭제했습니다.")
                    },
                    onRestore = { id ->
                        repository.restoreQuestion(id)
                        listTick++
                        toast("문제를 다시 출제합니다.")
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
        if (loading) return
        repository.reloadQuestions()
        val bundled = repository.bundledQuestionIds()
        val users = repository.userQuestionIds()
        if (raw.length < 200_000) {
            preview = QuestionImport.parse(raw, bundled, users, SourceGroups.ORIGIN_FILE)
            return
        }
        loading = true
        statusNote = "문항이 많아 검토하는 중…"
        Thread {
            val result = QuestionImport.parse(raw, bundled, users, SourceGroups.ORIGIN_FILE)
            runOnUiThread {
                loading = false
                statusNote = null
                preview = result
            }
        }.start()
    }

    private fun download(url: String) {
        val target = url.trim()
        if (!target.startsWith("https://") && !target.startsWith("http://")) {
            toast("http 또는 https 주소여야 합니다.")
            return
        }
        if (loading) return
        loading = true
        statusNote = "인터넷에서 받는 중…"
        preview = null
        Thread {
            try {
                val connection = (URL(target).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    connection.disconnect()
                    throw java.io.IOException("HTTP $code")
                }
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()
                if (text.isBlank()) throw java.io.IOException("빈 응답")
                repository.reloadQuestions()
                val result = repository.previewUrlImport(text)
                runOnUiThread {
                    loading = false
                    preview = result
                    statusNote = "인터넷에서 받았습니다. 아래 결과를 확인하고 반영하세요."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading = false
                    statusNote = null
                    toast("받아오지 못했습니다. 인터넷 연결을 확인해 주세요. (${e.message ?: "오류"})")
                }
            }
        }.start()
    }

    private fun commitImport() {
        val current = preview
        if (current == null || !current.hasChanges || loading) {
            toast("반영할 문제가 없습니다.")
            return
        }
        loading = true
        val removing = current.toRemove.size
        statusNote = if (current.urlSync && removing > 0) {
            "추가·갱신 ${current.toApply.size}문항, 삭제 ${removing}문항을 저장하는 중…"
        } else {
            "${current.toApply.size}문항을 저장하는 중…"
        }
        Thread {
            repository.applyImport(current)
            runOnUiThread {
                loading = false
                listTick++
                preview = null
                importText = ""
                statusNote = null
                val done = if (current.urlSync) {
                    "추가 ${current.toAdd.size}, 갱신 ${current.toUpdate.size}, 삭제 ${current.toRemove.size}문항을 반영했습니다."
                } else {
                    "${current.toApply.size}문항을 반영했습니다. 잠금화면 퀴즈에도 나옵니다."
                }
                toast(done)
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        if (::repository.isInitialized) {
            repository.reloadQuestions()
            listTick++
        }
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
    onDownload: (String) -> Unit,
    loading: Boolean,
    statusNote: String?,
    listTick: Int,
    onAdded: () -> Unit,
    onDelete: (Int) -> Unit,
    onRestore: (Int) -> Unit,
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
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModeChip("가져오기", mode == "import") { mode = "import" }
            ModeChip("직접 입력", mode == "form") { mode = "form" }
            ModeChip("목록 ${userQuestions.size}", mode == "list") { mode = "list" }
            ModeChip("출제 범위", mode == "subjects") { mode = "subjects" }
            ModeChip("제외 ${repository.excludedIds().size}", mode == "excluded") { mode = "excluded" }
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
                repository = repository,
                questions = userQuestions,
                modifier = Modifier.weight(1f),
                onDelete = { pendingDelete = it }
            )
            "subjects" -> SubjectFilter(
                repository = repository,
                listTick = listTick,
                modifier = Modifier.weight(1f)
            )
            "excluded" -> ExcludedList(
                repository = repository,
                questions = remember(listTick) { repository.excludedQuestions() },
                modifier = Modifier.weight(1f),
                onRestore = onRestore
            )
            else -> ImportPane(
                text = importText,
                onText = onImportText,
                preview = preview,
                onReview = onReview,
                onPickFile = onPickFile,
                onCommit = onCommitImport,
                onDownload = onDownload,
                loading = loading,
                statusNote = statusNote,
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
    onDownload: (String) -> Unit,
    loading: Boolean,
    statusNote: String?,
    modifier: Modifier
) {
    var url by remember { mutableStateOf(QuestionImport.DEFAULT_EXPORT_URL) }
    val canApply = preview?.hasChanges == true
    Column(modifier = modifier.verticalScroll(rememberScrollState()).imePadding()) {
        Text(
            "인터넷에서 받으면 그 목록에 맞춰 예전 인터넷 문제를 정리합니다. 직접 입력하거나 파일로 넣은 문제는 지우지 않습니다. 붙여넣기와 파일은 같은 번호만 갱신합니다.",
            color = Color(0xFFB0BEC5),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("인터넷 주소") },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onDownload(url) },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (loading) "받는 중…" else "인터넷에서 불러오기") }
        if (statusNote != null) {
            Spacer(Modifier.height(8.dp))
            Text(statusNote, color = Color(0xFF90CAF9), fontSize = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text("또는 JSON을 직접 넣습니다. sourceId 같은 추가 항목은 무시합니다.", color = Color(0xFFB0BEC5), fontSize = 13.sp)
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
                    preview.errors.take(8).forEach { line ->
                        Spacer(Modifier.height(4.dp))
                        Text("• $line", color = Color(0xFFEF9A9A), fontSize = 13.sp)
                    }
                    if (preview.errors.size > 8) {
                        Spacer(Modifier.height(4.dp))
                        Text("외 오류 ${preview.errors.size - 8}건", color = Color(0xFFEF9A9A), fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onCommit,
                enabled = canApply && !loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(applyLabel(preview))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun applyLabel(preview: QuestionImport.Preview): String {
    val apply = preview.toApply.size
    val remove = preview.toRemove.size
    if (apply == 0 && remove == 0) return "반영할 문제가 없습니다"
    if (remove == 0) return "${apply}문항 반영"
    if (apply == 0) return "${remove}문항 삭제 반영"
    return "${apply}문항 반영, ${remove}문항 삭제"
}

@Composable
private fun SubjectFilter(
    repository: QuizRepository,
    listTick: Int,
    modifier: Modifier
) {
    val subjects = remember(listTick) { repository.availableSubjects() }
    var selected by remember(listTick) { mutableStateOf(repository.lockScreenSubjects()) }
    var sources by remember(listTick) { mutableStateOf(repository.lockScreenSources()) }
    val selection = repository.lockScreenSelection()
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        Text(
            "잠금화면에 낼 출처와 과목입니다. 전체는 모두 냅니다. 고른 조합에 문제가 없으면 제외하지 않은 문제 전체로 돌아갑니다.",
            color = Color(0xFFB0BEC5),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "지금 출제 후보: ${selection.questions.size}문항",
            color = Color(0xFF90CAF9),
            fontWeight = FontWeight.Bold
        )
        if (selection.fellBack) {
            Spacer(Modifier.height(4.dp))
            Text(
                "고른 출처·과목에 문제가 없어, 제외하지 않은 문제 전체로 냅니다.",
                color = Color(0xFFFFCC80),
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("출처 구분", color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        FilterChip(
            selected = sources == null,
            onClick = {
                repository.setLockScreenSources(null)
                sources = null
            },
            label = { Text("전체") }
        )
        SourceGroups.ALL.forEach { group ->
            Spacer(Modifier.height(6.dp))
            val on = sources?.contains(group) == true
            FilterChip(
                selected = on,
                onClick = {
                    val next = if (sources == null) {
                        setOf(group)
                    } else if (group in sources!!) {
                        sources!! - group
                    } else {
                        sources!! + group
                    }
                    val stored = if (next.isEmpty() || next.size == SourceGroups.ALL.size) null else next
                    repository.setLockScreenSources(stored)
                    sources = stored
                },
                label = { Text(group) }
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("출제 과목", color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        FilterChip(
            selected = selected == null,
            onClick = {
                repository.setLockScreenSubjects(null)
                selected = null
            },
            label = { Text("전체") }
        )
        subjects.forEach { subject ->
            Spacer(Modifier.height(6.dp))
            val on = selected?.contains(subject) == true
            FilterChip(
                selected = on,
                onClick = {
                    val next = if (selected == null) {
                        setOf(subject)
                    } else if (subject in selected!!) {
                        selected!! - subject
                    } else {
                        selected!! + subject
                    }
                    val stored = if (next.isEmpty() || next.size == subjects.size) null else next
                    repository.setLockScreenSubjects(stored)
                    selected = stored
                },
                label = { Text(subject) }
            )
        }
        if (subjects.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("아직 과목이 있는 문제가 없습니다.", color = Color(0xFFB0BEC5))
        }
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
                                core = core,
                                origin = SourceGroups.ORIGIN_MANUAL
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
private fun ExcludedList(
    repository: QuizRepository,
    questions: List<Question>,
    modifier: Modifier,
    onRestore: (Int) -> Unit
) {
    if (questions.isEmpty()) {
        Text("제외한 문제가 없습니다.", color = Color(0xFFB0BEC5), modifier = modifier)
        return
    }
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(questions, key = { it.id }) { question ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E))) {
                Column(Modifier.padding(12.dp)) {
                    Text("#${question.id}", color = Color(0xFF90CAF9), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(question.question, color = Color.White, fontSize = 15.sp)
                    StatsLine(repository, question.id)
                    TextButton(onClick = { onRestore(question.id) }) { Text("복원") }
                }
            }
        }
    }
}

@Composable
private fun StatsLine(repository: QuizRepository, id: Int) {
    val stats = repository.questionStats(id)
    Text(
        "정답 ${stats.correct} / 오답 ${stats.wrong} · 연속정답 ${stats.streak}",
        color = Color(0xFFB0BEC5),
        fontSize = 12.sp
    )
}

@Composable
private fun QuestionList(
    repository: QuizRepository,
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
                        "#${question.id} · ${SourceGroups.of(question, bundled = false)}" +
                            (question.subject?.let { " · $it" } ?: "") +
                            if (question.core) " · 핵심" else "",
                        color = Color(0xFF90CAF9),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(question.question, color = Color.White, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    StatsLine(repository, question.id)
                    TextButton(onClick = { onDelete(question) }) {
                        Text("삭제", color = Color(0xFFEF9A9A))
                    }
                }
            }
        }
    }
}

package com.example.lockscreenquiz

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull

class QuizActivity : ComponentActivity() {
    private lateinit var repository: QuizRepository
    private var newQuestionTrigger by mutableStateOf(0)
    private var solved by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupLockScreenFlags()
        repository = QuizRepository(this)
        if (repository.isStrictLock()) QuizHold.hold() else QuizHold.release()

        setContent {
            MaterialTheme {
                QuizScreen(
                    repository = repository,
                    triggerKey = newQuestionTrigger,
                    strict = repository.isStrictLock(),
                    solved = solved,
                    onSolved = {
                        solved = true
                        QuizHold.release()
                    },
                    onUnlock = { leaveIntentionally() },
                    onEmergency = { leaveIntentionally() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::repository.isInitialized) repository.reloadQuestions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_RETURN, false)) return
        if (::repository.isInitialized) repository.reloadQuestions()
        newQuestionTrigger++
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        scheduleReturnIfHolding()
    }

    private fun scheduleReturnIfHolding() {
        val strict = ::repository.isInitialized && repository.isStrictLock()
        val screenOn = getSystemService(PowerManager::class.java)?.isInteractive != false
        if (!StrictLock.shouldBringBack(strict, solved || QuizHold.released(), screenOn, QuizHold.released())) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastReturnAt < 800) return
        lastReturnAt = now
        window.decorView.postDelayed({
            val stillOn = getSystemService(PowerManager::class.java)?.isInteractive != false
            if (!StrictLock.shouldBringBack(
                    repository.isStrictLock(),
                    solved || QuizHold.released(),
                    stillOn,
                    QuizHold.released()
                )
            ) {
                return@postDelayed
            }
            val back = Intent(this, QuizActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                putExtra(EXTRA_RETURN, true)
            }
            try {
                startActivity(back)
            } catch (_: Exception) {
            }
        }, 350)
    }

    private fun setupLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun leaveIntentionally() {
        QuizHold.release()
        solved = true
        unlockAndClose()
    }

    private fun unlockAndClose() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val km = getSystemService(KeyguardManager::class.java)
                if (km != null && km.isKeyguardLocked) {
                    km.requestDismissKeyguard(this, null)
                }
            }
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            finishAndRemoveTask()
        } else {
            finish()
        }
    }

    companion object {
        private const val EXTRA_RETURN = "return_to_quiz"
        private var lastReturnAt = 0L
    }
}

@Composable
fun QuizScreen(
    repository: QuizRepository,
    triggerKey: Int = 0,
    strict: Boolean = false,
    solved: Boolean = false,
    onSolved: () -> Unit = {},
    onUnlock: () -> Unit,
    onEmergency: () -> Unit = onUnlock
) {
    var currentQuestion by remember(triggerKey) { mutableStateOf(repository.getNextQuestion()) }
    var selectedOption by remember(triggerKey) { mutableStateOf<Int?>(null) }
    var isSubmitted by remember(triggerKey) { mutableStateOf(false) }
    var headerTaps by remember { mutableIntStateOf(0) }
    var excludedNote by remember(triggerKey) { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val locked = strict && !solved
    BackHandler(enabled = locked) { }

    val question = currentQuestion
    if (question == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF121212))
                .systemBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Button(onClick = onUnlock) { Text("문제 데이터가 없습니다. 닫기") }
        }
        return
    }

    val wrongCount = repository.getWrongCount(question.id)
    val totalCount = repository.getAllQuestions().size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // 상단 고정 헤더 영역 (문제 번호, 배지, 우측 상단 즉시 닫기 버튼)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "문제 #${question.id} · 전체 ${totalCount}문항",
                    color = Color(0xFF90CAF9),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.pointerInput(locked) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val up = withTimeoutOrNull(StrictLock.EMERGENCY_HOLD_MS) {
                                waitForUpOrCancellation()
                            }
                            if (!locked) return@awaitEachGesture
                            if (up == null) {
                                onEmergency()
                            } else {
                                headerTaps = StrictLock.recordTap(headerTaps)
                                if (StrictLock.emergencyByTaps(headerTaps)) onEmergency()
                            }
                        }
                    }
                )
                if (question.core) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xFFFFB300).copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                            .border(1.dp, Color(0xFFFFB300), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "★ 핵심빈출",
                            color = Color(0xFFFFD54F),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (!question.subject.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .background(Color(0xFF263238), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = question.subject,
                            color = Color(0xFFB0BEC5),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (wrongCount > 0) {
                    Text(
                        text = "오답 ${wrongCount}회",
                        color = Color(0xFFEF9A9A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!locked) {
                    TextButton(
                        onClick = onUnlock,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "✕ 닫기",
                            color = Color(0xFFB0BEC5),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 중앙 스크롤 영역 (문제 지문 + 보기 + 해설)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            // 문제 지문
            Text(
                text = question.question,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 28.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            // 객관식 보기 목록
            question.options.forEachIndexed { index, optionText ->
                val isCorrect = index == question.answer
                val isSelected = selectedOption == index

                val borderColor = when {
                    !isSubmitted -> if (isSelected) Color(0xFF64B5F6) else Color(0xFF333333)
                    isCorrect -> Color(0xFF4CAF50) // 정답: 초록색
                    isSelected && !isCorrect -> Color(0xFFE53935) // 내가 고른 오답: 빨간색
                    else -> Color(0xFF2C2C2C)
                }

                val bgColor = when {
                    !isSubmitted -> Color(0xFF1E1E1E)
                    isCorrect -> Color(0xFF1B3320)
                    isSelected && !isCorrect -> Color(0xFF3B1A1A)
                    else -> Color(0xFF1E1E1E)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .background(bgColor, RoundedCornerShape(10.dp))
                        .border(2.dp, borderColor, RoundedCornerShape(10.dp))
                        .clickable(enabled = !isSubmitted) {
                            selectedOption = index
                            isSubmitted = true
                            repository.recordResult(question.id, isCorrect)
                            if (isCorrect) onSolved()
                        }
                        .padding(16.dp)
                ) {
                    Text(
                        text = "${index + 1}. $optionText",
                        color = Color.White,
                        fontSize = 16.sp,
                        lineHeight = 22.sp
                    )
                }
            }

            // 해설 영역 (보기 선택 즉시 노출)
            if (isSubmitted) {
                Spacer(modifier = Modifier.height(16.dp))
                val isUserCorrect = selectedOption == question.answer
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF263238)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (isUserCorrect) "정답입니다!" else "오답입니다 (정답: ${question.answer + 1}번 · ${question.options.getOrNull(question.answer) ?: ""})",
                            color = if (isUserCorrect) Color(0xFF81C784) else Color(0xFFE57373),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = question.explanation,
                            color = Color(0xFFECEFF1),
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        if (!question.source.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "출처: ${question.source}",
                                color = Color(0xFF90A4AE),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                repository.excludeQuestion(question.id)
                                val alreadyRight = selectedOption == question.answer
                                if (locked && !alreadyRight) {
                                    val next = repository.getNextQuestion()
                                    if (next == null) {
                                        onUnlock()
                                    } else {
                                        currentQuestion = next
                                        selectedOption = null
                                        isSubmitted = false
                                        excludedNote = false
                                    }
                                } else {
                                    excludedNote = true
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                        ) {
                            Text("이 문제 제외", color = Color(0xFF90A4AE), fontSize = 13.sp)
                        }
                        if (excludedNote) {
                            Text(
                                "제외했습니다. 다음 문제부터 잠금화면에 나오지 않습니다.",
                                color = Color(0xFFB0BEC5),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 하단 고정 액션 버튼 영역 (스크롤 영역 바깥에 고정 배치 & 언제든 닫기 가능)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    currentQuestion = repository.getNextQuestion()
                    selectedOption = null
                    isSubmitted = false
                    excludedNote = false
                },
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text("다음 문제", color = Color.White)
            }

            Button(
                onClick = onUnlock,
                enabled = !locked,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (!locked) Color(0xFF1976D2) else Color(0xFF455A64),
                    disabledContainerColor = Color(0xFF2C2C2C)
                ),
                modifier = Modifier.weight(1f).height(52.dp)
            ) {
                Text(
                    if (locked) "정답을 맞히면 열립니다" else "잠금해제 (닫기)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (locked) 13.sp else 14.sp
                )
            }
        }
    }
}

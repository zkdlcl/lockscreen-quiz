package com.example.lockscreenquiz

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.random.Random

class QuizRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("quiz_stats", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("quiz_settings", Context.MODE_PRIVATE)
    private val userStore = UserQuestionStore(context)
    private var bundledQuestions: List<Question> = emptyList()
    private var userQuestions: List<Question> = emptyList()
    private var questions: List<Question> = emptyList()
    private var yearFactsData: YearFactsData = YearFactsData()
    private var lastQuestionId: Int = -1
    private var excludedIds: Set<Int> = emptySet()

    init {
        excludedIds = readExcludedIds()
        loadQuestions()
        loadYearFacts()
    }

    fun reloadQuestions() {
        excludedIds = readExcludedIds()
        loadQuestions()
    }

    private fun loadQuestions() {
        bundledQuestions = readBundledQuestions()
        userQuestions = userStore.load()
        questions = QuestionImport.merge(bundledQuestions, userQuestions)
    }

    private fun readBundledQuestions(): List<Question> {
        return try {
            val jsonString = context.assets.open("questions.json")
                .bufferedReader()
                .use { it.readText() }
            val listType = object : TypeToken<List<Question>>() {}.type
            Gson().fromJson<List<Question>>(jsonString, listType) ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun loadYearFacts() {
        try {
            val jsonString = context.assets.open("ihl_years_facts.json")
                .bufferedReader()
                .use { it.readText() }
            yearFactsData = Gson().fromJson(jsonString, YearFactsData::class.java)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getAllQuestions(): List<Question> = questions

    fun getUserQuestions(): List<Question> = userQuestions

    fun getYearFactsData(): YearFactsData = yearFactsData

    fun bundledQuestionIds(): Set<Int> = bundledQuestions.map { it.id }.toSet()

    fun userQuestionIds(): Set<Int> = userQuestions.map { it.id }.toSet()

    fun takenQuestionIds(): Set<Int> = questions.map { it.id }.toSet()

    fun nextUserQuestionId(): Int = userStore.nextId(takenQuestionIds())

    fun previewImport(raw: String, origin: String? = null): QuestionImport.Preview =
        QuestionImport.parse(raw, bundledQuestionIds(), userQuestionIds(), origin)

    fun previewUrlImport(raw: String): QuestionImport.Preview {
        val parsed = QuestionImport.parse(raw, bundledQuestionIds(), userQuestionIds(), SourceGroups.ORIGIN_URL)
        return QuestionImport.urlSyncPreview(parsed, userQuestions)
    }

    fun addUserQuestions(incoming: List<Question>) {
        if (incoming.isEmpty()) return
        userStore.upsertAll(incoming)
        reloadQuestions()
    }

    fun applyImport(preview: QuestionImport.Preview) {
        if (!preview.hasChanges) return
        if (preview.urlSync) {
            userStore.syncUrl(preview.toApply, preview.toRemove.map { it.id }.toSet())
        } else if (preview.toApply.isNotEmpty()) {
            userStore.upsertAll(preview.toApply)
        }
        reloadQuestions()
    }

    fun addUserQuestion(question: Question) {
        addUserQuestions(listOf(question))
    }

    fun deleteUserQuestion(id: Int) {
        userStore.delete(id)
        reloadQuestions()
    }

    fun availableSubjects(): List<String> {
        val seen = LinkedHashSet<String>()
        for (question in questions) {
            val subject = question.subject?.trim().orEmpty()
            if (subject.isNotEmpty()) seen += subject
        }
        return seen.toList()
    }

    /** null 이면 전체 과목. quiz_stats 와 분리해서 오답 초기화에 지워지지 않는다. */
    fun lockScreenSubjects(): Set<String>? {
        if (!settings.contains(KEY_SUBJECTS)) return null
        return settings.getStringSet(KEY_SUBJECTS, emptySet())?.toSet()
    }

    fun isStrictLock(): Boolean = settings.getBoolean(KEY_STRICT, true)

    fun setStrictLock(enabled: Boolean) {
        settings.edit().putBoolean(KEY_STRICT, enabled).apply()
    }

    fun setLockScreenSubjects(subjects: Set<String>?) {
        val editor = settings.edit()
        if (subjects == null) editor.remove(KEY_SUBJECTS) else editor.putStringSet(KEY_SUBJECTS, subjects)
        editor.apply()
    }

    /** null 이면 출처 전체. */
    fun lockScreenSources(): Set<String>? {
        if (!settings.contains(KEY_SOURCES)) return null
        return settings.getStringSet(KEY_SOURCES, emptySet())?.toSet()
    }

    fun setLockScreenSources(sources: Set<String>?) {
        val editor = settings.edit()
        if (sources == null) editor.remove(KEY_SOURCES) else editor.putStringSet(KEY_SOURCES, sources)
        editor.apply()
    }

    fun excludedIds(): Set<Int> = excludedIds

    fun excludeQuestion(id: Int) {
        excludedIds = excludedIds + id
        writeExcludedIds()
    }

    fun restoreQuestion(id: Int) {
        excludedIds = excludedIds - id
        writeExcludedIds()
    }

    fun excludedQuestions(): List<Question> = questions.filter { it.id in excludedIds }

    fun lockScreenSelection(): PoolSelection = QuestionPicker.select(
        questions,
        lockScreenSubjects(),
        lockScreenSources(),
        excludedIds,
        bundledQuestionIds()
    )

    fun lockScreenPool(): List<Question> = lockScreenSelection().questions

    fun lockScreenScopeLabel(): String {
        val sources = lockScreenSources()?.joinToString(", ") ?: "전체 출처"
        val subjects = lockScreenSubjects()?.joinToString(", ") ?: "전체 과목"
        val fallback = if (lockScreenSelection().fellBack) " · 맞는 문제가 없어 제외하지 않은 전체" else ""
        return "$sources · $subjects$fallback"
    }

    private fun readExcludedIds(): Set<Int> {
        val raw = settings.getStringSet(KEY_EXCLUDED, emptySet()) ?: emptySet()
        return raw.mapNotNull { it.toIntOrNull() }.toSet()
    }

    private fun writeExcludedIds() {
        settings.edit().putStringSet(KEY_EXCLUDED, excludedIds.map { it.toString() }.toSet()).commit()
    }

    data class QuestionStats(val seen: Int, val correct: Int, val wrong: Int, val streak: Int, val answered: Int)

    fun questionStats(questionId: Int): QuestionStats {
        val answered = prefs.getInt(solvedKey(questionId), 0)
        val seen = if (prefs.contains(seenKey(questionId))) {
            prefs.getInt(seenKey(questionId), 0)
        } else {
            answered
        }
        return QuestionStats(
            seen = seen,
            correct = prefs.getInt(correctKey(questionId), 0),
            wrong = prefs.getInt(wrongKey(questionId), 0),
            streak = prefs.getInt(streakKey(questionId), 0),
            answered = answered
        )
    }

    fun hasLearningStats(): Boolean {
        return prefs.all.keys.any { key ->
            key.startsWith("wrong_") || key.startsWith("solved_") ||
                key.startsWith("seen_") || key.startsWith("correct_") ||
                key.startsWith("streak_")
        }
    }

    // 안 푼 문제를 먼저 섞고, 연속 정답은 줄이며, 남은 오답은 다시 올린다.
    fun getNextQuestion(): Question? {
        val pool = lockScreenPool()
        val chosen = QuestionPicker.pick(
            questions = pool,
            weightOf = { question ->
                val stats = questionStats(question.id)
                QuestionWeight.weight(
                    core = question.core,
                    unseen = stats.seen <= 0 && stats.answered <= 0,
                    wrong = stats.wrong,
                    streak = stats.streak
                )
            },
            avoidId = lastQuestionId,
            nextInt = { bound -> Random.nextInt(bound) }
        )
        if (chosen != null) {
            lastQuestionId = chosen.id
            markSeen(chosen.id)
        }
        return chosen
    }

    private fun markSeen(questionId: Int) {
        val stats = questionStats(questionId)
        prefs.edit().putInt(seenKey(questionId), stats.seen + 1).apply()
    }

    fun recordResult(questionId: Int, isCorrect: Boolean) {
        val stats = questionStats(questionId)
        val next = QuestionWeight.advance(stats.wrong, stats.streak, isCorrect)
        prefs.edit()
            .putInt(solvedKey(questionId), stats.answered + 1)
            .putInt(wrongKey(questionId), next.wrong)
            .putInt(streakKey(questionId), next.streak)
            .putInt(correctKey(questionId), stats.correct + if (isCorrect) 1 else 0)
            .apply()
    }

    fun getWrongCount(questionId: Int): Int {
        return prefs.getInt(wrongKey(questionId), 0)
    }

    fun getSolvedCount(questionId: Int): Int {
        return prefs.getInt(solvedKey(questionId), 0)
    }

    fun getWrongQuestionsCount(): Int {
        return questions.count { getWrongCount(it.id) > 0 }
    }

    /** quiz_stats 전체를 지운다. wrong_/solved_ 와 seen_/correct_/streak_ 가 함께 사라진다. */
    fun resetAllStats() {
        prefs.edit().clear().apply()
    }

    companion object {
        private fun wrongKey(id: Int) = "wrong_$id"
        private fun solvedKey(id: Int) = "solved_$id"
        private fun seenKey(id: Int) = "seen_$id"
        private fun correctKey(id: Int) = "correct_$id"
        private fun streakKey(id: Int) = "streak_$id"

        private const val KEY_SUBJECTS = "lock_screen_subjects"
        private const val KEY_SOURCES = "lock_screen_sources"
        private const val KEY_EXCLUDED = "excluded_ids"
        private const val KEY_STRICT = "strict_lock"
    }
}

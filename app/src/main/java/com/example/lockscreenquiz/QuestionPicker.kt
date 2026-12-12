package com.example.lockscreenquiz

/**
 * 문항 수만큼 리스트를 늘리지 않고 가중치로 고른다.
 * 핵심은 2, 그 외는 1, 오답 1회마다 +3. 직전 문항은 최대 10번 피한다.
 */
data class PoolSelection(val questions: List<Question>, val fellBack: Boolean)

object QuestionPicker {
    fun pool(questions: List<Question>, subjects: Set<String>?): List<Question> =
        select(questions, subjects, sources = null, excluded = emptySet(), bundledIds = emptySet()).questions

    /**
     * 출처·과목·제외를 모두 적용한다.
     * 고른 조합에 문제가 없으면 제외하지 않은 문제 전체로 돌아간다.
     */
    fun select(
        questions: List<Question>,
        subjects: Set<String>?,
        sources: Set<String>?,
        excluded: Set<Int>,
        bundledIds: Set<Int>
    ): PoolSelection {
        val eligible = if (excluded.isEmpty()) questions else questions.filter { it.id !in excluded }
        val sourced = if (sources == null) {
            eligible
        } else {
            eligible.filter { SourceGroups.of(it, it.id in bundledIds) in sources }
        }
        val filtered = if (subjects == null) {
            sourced
        } else {
            sourced.filter { question ->
                val subject = question.subject?.trim().orEmpty()
                subject.isNotEmpty() && subject in subjects
            }
        }
        if (filtered.isNotEmpty()) return PoolSelection(filtered, fellBack = false)
        val narrowed = sources != null || subjects != null
        if (narrowed && eligible.isNotEmpty()) return PoolSelection(eligible, fellBack = true)
        return PoolSelection(eligible, fellBack = false)
    }

    fun pick(
        questions: List<Question>,
        weightOf: (Question) -> Int,
        avoidId: Int,
        nextInt: (Int) -> Int
    ): Question? {
        if (questions.isEmpty()) return null
        if (questions.size == 1) return questions.first()
        var total = 0L
        val weights = IntArray(questions.size)
        for (index in questions.indices) {
            val weight = weightOf(questions[index]).coerceAtLeast(0)
            weights[index] = weight
            total += weight
        }
        if (total <= 0L) return questions.first()
        fun one(): Question {
            var ticket = if (total <= Int.MAX_VALUE) {
                nextInt(total.toInt()).toLong()
            } else {
                (Math.random() * total).toLong().coerceIn(0L, total - 1)
            }
            for (index in questions.indices) {
                ticket -= weights[index]
                if (ticket < 0) return questions[index]
            }
            return questions.last()
        }
        var chosen = one()
        var attempts = 0
        while (chosen.id == avoidId && attempts < 10) {
            chosen = one()
            attempts++
        }
        return chosen
    }
}

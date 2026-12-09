package com.example.lockscreenquiz

/**
 * 문항 수만큼 리스트를 늘리지 않고 가중치로 고른다.
 * 핵심은 2, 그 외는 1, 오답 1회마다 +3. 직전 문항은 최대 10번 피한다.
 */
object QuestionPicker {
    fun pool(questions: List<Question>, subjects: Set<String>?): List<Question> {
        if (subjects == null) return questions
        val filtered = questions.filter { question ->
            val subject = question.subject?.trim().orEmpty()
            subject.isNotEmpty() && subject in subjects
        }
        return filtered.ifEmpty { questions }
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

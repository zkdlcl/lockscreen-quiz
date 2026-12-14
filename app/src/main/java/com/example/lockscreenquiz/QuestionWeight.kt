package com.example.lockscreenquiz

/**
 * 출제 가중치. pick()이 정수만 받으므로 10배 스케일이다.
 *
 * 비핵심 기본 10, 핵심 기본 20.
 * 한 번도 안 푼 문제(seen 0, 풀이 0)는 +40.
 * 남은 오답 1개당 +30.
 * 연속 정답 1회마다 합을 2로 나누고, 결과는 최소 1.
 *
 * 예: 안 푼 비핵심 50, 푼 비핵심 10, 오답 1개 40, 연속 1회 5, 연속이 길어도 1.
 */
object QuestionWeight {
    const val SCALE = 10
    const val UNSEEN_BONUS = 4 * SCALE
    const val WRONG_STEP = 3 * SCALE
    const val FLOOR = 1

    data class AfterAnswer(val wrong: Int, val streak: Int)

    fun weight(core: Boolean, unseen: Boolean, wrong: Int, streak: Int): Int {
        val base = if (core) 2 * SCALE else SCALE
        val raw = base + (if (unseen) UNSEEN_BONUS else 0) + wrong.coerceAtLeast(0) * WRONG_STEP
        val shift = streak.coerceAtLeast(0)
        val decayed = if (shift >= 31) 0 else raw ushr shift
        return decayed.coerceAtLeast(FLOOR)
    }

    /** 오답이면 연속 정답을 0으로 되돌리고 오답을 1 올린다. 정답이면 오답을 1 깎고 연속을 1 올린다. */
    fun advance(wrong: Int, streak: Int, correct: Boolean): AfterAnswer {
        return if (correct) {
            AfterAnswer((wrong - 1).coerceAtLeast(0), streak.coerceAtLeast(0) + 1)
        } else {
            AfterAnswer(wrong.coerceAtLeast(0) + 1, 0)
        }
    }
}

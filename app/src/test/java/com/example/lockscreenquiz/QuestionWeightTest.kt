package com.example.lockscreenquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionWeightTest {
    @Test
    fun unseenOutweighsSeenAndWrongRaisesWeight() {
        val unseen = QuestionWeight.weight(core = false, unseen = true, wrong = 0, streak = 0)
        val seen = QuestionWeight.weight(core = false, unseen = false, wrong = 0, streak = 0)
        val oneWrong = QuestionWeight.weight(core = false, unseen = false, wrong = 1, streak = 0)
        assertEquals(50, unseen)
        assertEquals(10, seen)
        assertEquals(40, oneWrong)
        assertTrue(unseen > seen)
        assertTrue(oneWrong > seen)
    }

    @Test
    fun streakLowersWeightButNeverReachesZero() {
        val fresh = QuestionWeight.weight(core = false, unseen = false, wrong = 0, streak = 0)
        val once = QuestionWeight.weight(core = false, unseen = false, wrong = 0, streak = 1)
        val twice = QuestionWeight.weight(core = false, unseen = false, wrong = 0, streak = 2)
        val mastered = QuestionWeight.weight(core = true, unseen = false, wrong = 0, streak = 40)
        assertEquals(10, fresh)
        assertEquals(5, once)
        assertEquals(2, twice)
        assertTrue(fresh > once && once > twice)
        assertEquals(QuestionWeight.FLOOR, mastered)
        assertTrue(mastered > 0)
    }

    @Test
    fun wrongResetsStreakAndCorrectShrinksWrongCount() {
        val missed = QuestionWeight.advance(wrong = 2, streak = 4, correct = false)
        assertEquals(3, missed.wrong)
        assertEquals(0, missed.streak)

        val hit = QuestionWeight.advance(wrong = 2, streak = 0, correct = true)
        assertEquals(1, hit.wrong)
        assertEquals(1, hit.streak)

        val cleared = QuestionWeight.advance(wrong = 0, streak = 1, correct = true)
        assertEquals(0, cleared.wrong)
        assertEquals(2, cleared.streak)
    }

    @Test
    fun coreBaseIsHigherBeforeDecay() {
        val core = QuestionWeight.weight(core = true, unseen = false, wrong = 0, streak = 0)
        val plain = QuestionWeight.weight(core = false, unseen = false, wrong = 0, streak = 0)
        assertEquals(20, core)
        assertEquals(10, plain)
    }
}

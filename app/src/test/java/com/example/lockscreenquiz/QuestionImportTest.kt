package com.example.lockscreenquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionImportTest {
    private val sample = """
        {
          "id": 201,
          "question": "기출 예시",
          "options": ["가", "나", "다", "라"],
          "answer": 1,
          "explanation": "나 가 정답",
          "subject": "정관",
          "source": "2024 기출",
          "core": false
        }
    """.trimIndent()

    @Test
    fun singleObjectAndArray() {
        val one = QuestionImport.parse(sample, emptySet())
        assertEquals(1, one.toAdd.size)
        assertEquals(1, one.toAdd[0].answer)
        assertTrue(one.errors.isEmpty())

        val many = QuestionImport.parse("[$sample]", emptySet())
        assertEquals(listOf(201), many.toAdd.map { it.id })
    }

    @Test
    fun skipsDuplicateIdsAndReportsErrors() {
        val json = """
            [
              $sample,
              {"id":201,"question":"또","options":["a","b"],"answer":0,"explanation":""},
              {"id":5,"question":"기본과 겹침","options":["a","b"],"answer":0,"explanation":""},
              {"id":0,"question":"잘못된 번호","options":["a","b"],"answer":0,"explanation":""},
              {"question":"id 없음","options":["a","b"],"answer":0,"explanation":""},
              {"id":9,"question":"정답 범위","options":["a","b"],"answer":3,"explanation":""}
            ]
        """.trimIndent()
        val preview = QuestionImport.parse(json, setOf(5))
        assertEquals(listOf(201), preview.toAdd.map { it.id })
        assertEquals(listOf(5), preview.skippedBundledIds)
        assertEquals(listOf(201), preview.duplicateInFileIds)
        assertEquals(3, preview.errors.size)
        assertTrue(preview.summaryLines().any { it.contains("새로 추가: 1문항") })
    }

    @Test
    fun reimportUpdatesExistingUserQuestion() {
        val updated = sample.replace("기출 예시", "수정된 지문")
        val preview = QuestionImport.parse(updated, bundledIds = emptySet(), userIds = setOf(201))
        assertTrue(preview.toAdd.isEmpty())
        assertEquals("수정된 지문", preview.toUpdate.single().question)
        assertEquals(1, preview.toApply.size)
    }

    @Test
    fun acceptsSourceIdOxAndProvisionalNote() {
        val json = """
            {"id":1390,"sourceId":"sen-003-1","question":"OX","options":["O","X"],"answer":1,"explanation":"[잠정] 확인","subject":"조직법","source":"2024","core":true}
        """.trimIndent()
        val preview = QuestionImport.parse(json, emptySet())
        val question = preview.toAdd.single()
        assertEquals(listOf("O", "X"), question.options)
        assertEquals(1, question.answer)
        assertTrue(question.explanation.contains("[잠정]"))
        assertTrue(question.core)
        assertTrue(preview.errors.isEmpty())
    }

    @Test
    fun weightingPrefersCoreWithoutExpandingThePool() {
        val plain = question(1, "일반").copy(core = false)
        val core = question(2, "핵심").copy(core = true)
        var coreHits = 0
        val random = kotlin.random.Random(1)
        repeat(2000) {
            val picked = QuestionPicker.pick(
                listOf(plain, core),
                weightOf = { if (it.core) 2 else 1 },
                avoidId = -1
            ) { bound -> random.nextInt(bound) }
            if (picked?.id == 2) coreHits++
        }
        assertTrue(coreHits in 1100..1500)
    }

    @Test
    fun subjectFilterFallsBackWhenEmpty() {
        val questions = listOf(question(1, "가").copy(subject = "정관"), question(2, "나").copy(subject = "조직법"))
        assertEquals(1, QuestionPicker.pool(questions, setOf("정관")).size)
        assertEquals(2, QuestionPicker.pool(questions, setOf("없는과목")).size)
        assertEquals(2, QuestionPicker.pool(questions, null).size)
    }

    @Test
    fun rejectsBrokenJson() {
        val preview = QuestionImport.parse("{", emptySet())
        assertTrue(preview.toAdd.isEmpty())
        assertTrue(preview.errors.single().contains("JSON"))
    }

    @Test
    fun mergeKeepsBundledQuestionWhenIdsCollide() {
        val bundled = listOf(question(5, "기본"))
        val user = listOf(question(5, "사용자"), question(8, "추가"))
        val merged = QuestionImport.merge(bundled, user)
        assertEquals(listOf("기본", "추가"), merged.map { it.question })
    }

    private fun question(id: Int, text: String) = Question(
        id = id,
        question = text,
        options = listOf("a", "b"),
        answer = 0,
        explanation = ""
    )
}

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
    fun categoryIsOptionalAndStored() {
        val withCategory = QuestionImport.parse(
            sample.replace("\"core\": false", "\"core\": false, \"category\": \"기출\""),
            emptySet(),
            origin = SourceGroups.ORIGIN_URL
        )
        assertEquals("기출", withCategory.toAdd.single().category)
        assertEquals(SourceGroups.ORIGIN_URL, withCategory.toAdd.single().origin)

        val omitted = QuestionImport.parse(sample, emptySet())
        assertEquals(null, omitted.toAdd.single().category)
        assertTrue(omitted.errors.isEmpty())
    }

    @Test
    fun sourceGroupsFollowCategoryOriginAndStudyMarkers() {
        val bundled = question(1, "기본").copy(category = "스터디", source = "전영민")
        assertEquals(SourceGroups.BUNDLED, SourceGroups.of(bundled, bundled = true))

        val exam = question(2, "기출").copy(origin = SourceGroups.ORIGIN_URL, category = "기출", source = "전영민")
        assertEquals(SourceGroups.EXAM, SourceGroups.of(exam, bundled = false))

        val studyCategory = question(3, "스터디").copy(category = "스터디")
        assertEquals(SourceGroups.STUDY, SourceGroups.of(studyCategory, bundled = false))

        val studySource = question(4, "이름").copy(source = "이재길 정리")
        val studySen = question(5, "코드").copy(source = "2024", sourceId = "sen-9")
        val studyWord = question(6, "단어").copy(source = "주말 스터디")
        assertEquals(SourceGroups.STUDY, SourceGroups.of(studySource, false))
        assertEquals(SourceGroups.STUDY, SourceGroups.of(studySen, false))
        assertEquals(SourceGroups.STUDY, SourceGroups.of(studyWord, false))

        val plainUrl = question(7, "평문").copy(origin = SourceGroups.ORIGIN_URL, source = "2023 기출")
        assertEquals(SourceGroups.EXAM, SourceGroups.of(plainUrl, false))

        val typed = question(8, "손수").copy(origin = SourceGroups.ORIGIN_MANUAL, category = "기출")
        val filed = question(9, "파일").copy(origin = SourceGroups.ORIGIN_FILE, source = "황해민")
        assertEquals(SourceGroups.MANUAL, SourceGroups.of(typed, false))
        assertEquals(SourceGroups.MANUAL, SourceGroups.of(filed, false))
    }

    @Test
    fun sourceAndSubjectFilterFallsBackAndSkipsExcluded() {
        val bundled = question(1, "기본").copy(subject = "정관")
        val exam = question(2, "기출").copy(subject = "조직법", origin = SourceGroups.ORIGIN_URL, category = "기출")
        val study = question(3, "스터디").copy(subject = "정관", origin = SourceGroups.ORIGIN_URL, source = "스터디")
        val questions = listOf(bundled, exam, study)
        val bundledIds = setOf(1)

        val matched = QuestionPicker.select(
            questions,
            subjects = setOf("조직법"),
            sources = setOf(SourceGroups.EXAM),
            excluded = emptySet(),
            bundledIds = bundledIds
        )
        assertEquals(listOf(2), matched.questions.map { it.id })
        assertTrue(!matched.fellBack)

        val emptyCombo = QuestionPicker.select(
            questions,
            subjects = setOf("정관"),
            sources = setOf(SourceGroups.EXAM),
            excluded = emptySet(),
            bundledIds = bundledIds
        )
        assertTrue(emptyCombo.fellBack)
        assertEquals(listOf(1, 2, 3), emptyCombo.questions.map { it.id })

        val withoutExcluded = QuestionPicker.select(
            questions,
            subjects = null,
            sources = null,
            excluded = setOf(1, 3),
            bundledIds = bundledIds
        )
        assertEquals(listOf(2), withoutExcluded.questions.map { it.id })
        assertTrue(!withoutExcluded.fellBack)

        val excludedEmptiesCombo = QuestionPicker.select(
            questions,
            subjects = setOf("조직법"),
            sources = setOf(SourceGroups.EXAM),
            excluded = setOf(2),
            bundledIds = bundledIds
        )
        assertTrue(excludedEmptiesCombo.fellBack)
        assertEquals(listOf(1, 3), excludedEmptiesCombo.questions.map { it.id })
    }

    @Test
    fun urlSyncDropsRemovedQuestionsAndKeepsManualOnes() {
        val existing = listOf(
            question(1, "옛 기출").copy(origin = SourceGroups.ORIGIN_URL),
            question(2, "남는 기출").copy(origin = SourceGroups.ORIGIN_URL),
            question(3, "손수").copy(origin = SourceGroups.ORIGIN_MANUAL),
            question(4, "예전").copy(origin = null),
            question(5, "파일").copy(origin = SourceGroups.ORIGIN_FILE)
        )
        val raw = """
            [
              {"id":2,"question":"갱신","options":["a","b"],"answer":0,"explanation":"","category":"기출"},
              {"id":3,"question":"손수를 덮으려 함","options":["a","b"],"answer":0,"explanation":""},
              {"id":9,"question":"신규","options":["a","b"],"answer":0,"explanation":"","source":"전영민 스터디","sourceId":"sen-1"}
            ]
        """.trimIndent()
        val parsed = QuestionImport.parse(
            raw,
            bundledIds = emptySet(),
            userIds = existing.map { it.id }.toSet(),
            origin = SourceGroups.ORIGIN_URL
        )
        val preview = QuestionImport.urlSyncPreview(parsed, existing)
        assertEquals(listOf(9), preview.toAdd.map { it.id })
        assertEquals(listOf(2), preview.toUpdate.map { it.id })
        assertEquals(setOf(1, 4), preview.toRemove.map { it.id }.toSet())
        assertEquals(listOf(3), preview.skippedKeptIds)
        assertEquals(SourceGroups.STUDY, SourceGroups.of(preview.toAdd.single(), bundled = false))
        assertEquals(SourceGroups.EXAM, SourceGroups.of(preview.toUpdate.single(), bundled = false))
        assertTrue(preview.summaryLines().any { it.contains("인터넷 목록에서 빠져 삭제: 2문항") })
        assertTrue(preview.hasChanges)

        val fileOnly = QuestionImport.parse(raw, emptySet(), existing.map { it.id }.toSet(), SourceGroups.ORIGIN_FILE)
        assertTrue(fileOnly.toRemove.isEmpty())
        assertTrue(!fileOnly.urlSync)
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

package com.example.lockscreenquiz

/** 잠금화면에 낼 출처 묶음. 기본 문제는 앱에 들어 있는 문항이다. */
object SourceGroups {
    const val BUNDLED = "기본 문제"
    const val EXAM = "기출"
    const val STUDY = "스터디"
    const val MANUAL = "직접 추가"
    val ALL = listOf(BUNDLED, EXAM, STUDY, MANUAL)

    const val ORIGIN_URL = "url"
    const val ORIGIN_FILE = "file"
    const val ORIGIN_MANUAL = "manual"

    private val studyNames = listOf("전영민", "이재길", "황해민")

    fun of(question: Question, bundled: Boolean): String {
        if (bundled) return BUNDLED
        if (question.origin == ORIGIN_MANUAL || question.origin == ORIGIN_FILE) return MANUAL
        val category = question.category?.trim().orEmpty()
        if (category == EXAM || category == STUDY) return category
        if (looksLikeStudy(question.source, question.sourceId)) return STUDY
        return EXAM
    }

    /** 인터넷 동기화로 지워도 되는 문항. 출처 표시가 없는 예전 가져오기도 포함한다. */
    fun urlManaged(question: Question): Boolean {
        val origin = question.origin?.trim().orEmpty()
        return origin.isEmpty() || origin == ORIGIN_URL
    }

    fun looksLikeStudy(source: String?, sourceId: String?): Boolean {
        val blob = listOfNotNull(source, sourceId).joinToString(" ")
        if (blob.contains("스터디")) return true
        if (studyNames.any { blob.contains(it) }) return true
        if (blob.contains("sen-")) return true
        return false
    }
}

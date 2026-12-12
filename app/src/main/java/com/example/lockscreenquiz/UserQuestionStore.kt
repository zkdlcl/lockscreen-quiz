package com.example.lockscreenquiz

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * 사용자가 가져온 문제. 앱 업데이트 후에도 남는 filesDir 에 둔다.
 * 오답 기록(quiz_stats)과는 파일을 나누어, 기록 초기화가 문제를 지우지 않게 한다.
 */
class UserQuestionStore(context: Context) {
    private val file = File(context.filesDir, "user-questions.json")
    private val gson = Gson()
    private val listType = object : TypeToken<List<Question>>() {}.type

    fun load(): List<Question> {
        if (!file.exists()) return emptyList()
        return try {
            gson.fromJson<List<Question>>(file.readText(), listType) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(questions: List<Question>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(gson.toJson(questions))
        if (file.exists() && !file.delete()) {
            file.writeText(tmp.readText())
            tmp.delete()
            return
        }
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** 같은 id는 제자리에서 바꾸고, 새 id는 뒤에 붙인다. */
    fun upsertAll(incoming: List<Question>): List<Question> {
        if (incoming.isEmpty()) return load()
        val byId = LinkedHashMap<Int, Question>()
        for (question in load()) byId[question.id] = question
        for (question in incoming) byId[question.id] = question
        val saved = byId.values.toList()
        save(saved)
        return saved
    }

    /** 인터넷 목록에 없는 url·예전 가져오기를 지우고, 받은 문항으로 갈아끼운다. */
    fun syncUrl(incoming: List<Question>, removeIds: Set<Int>): List<Question> {
        val byId = LinkedHashMap<Int, Question>()
        for (question in load()) {
            if (question.id in removeIds) continue
            byId[question.id] = question
        }
        for (question in incoming) {
            val existing = byId[question.id]
            if (existing?.origin == SourceGroups.ORIGIN_MANUAL || existing?.origin == SourceGroups.ORIGIN_FILE) {
                continue
            }
            byId[question.id] = question.copy(origin = SourceGroups.ORIGIN_URL)
        }
        val saved = byId.values.toList()
        save(saved)
        return saved
    }

    fun delete(id: Int): List<Question> {
        val next = load().filter { it.id != id }
        save(next)
        return next
    }

    fun nextId(taken: Set<Int>): Int {
        var n = ((taken.maxOrNull() ?: 0) + 1).coerceAtLeast(1)
        while (n in taken) n++
        return n
    }
}

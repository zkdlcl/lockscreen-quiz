package com.example.lockscreenquiz

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 붙여넣기·파일로 받은 JSON을 검증한다.
 * 형식은 assets/questions.json 과 같다. 객체 하나 또는 배열.
 */
object QuestionImport {
    const val DEFAULT_EXPORT_URL =
        "https://raw.githubusercontent.com/zkdlcl/regulation-study-app/main/site/data/export/lockscreen-quiz.json"

    data class Preview(
        val toAdd: List<Question>,
        val toUpdate: List<Question>,
        val skippedBundledIds: List<Int>,
        val duplicateInFileIds: List<Int>,
        val errors: List<String>,
        val toRemove: List<Question> = emptyList(),
        val skippedKeptIds: List<Int> = emptyList(),
        val urlSync: Boolean = false
    ) {
        val toApply: List<Question> get() = toAdd + toUpdate
        val hasChanges: Boolean get() = toApply.isNotEmpty() || toRemove.isNotEmpty()

        fun summaryLines(): List<String> {
            val lines = mutableListOf(
                "새로 추가: ${toAdd.size}문항",
                "같은 번호 갱신: ${toUpdate.size}문항"
            )
            if (urlSync) {
                lines += "인터넷 목록에서 빠져 삭제: ${toRemove.size}문항"
            }
            if (skippedBundledIds.isNotEmpty()) {
                lines += "기본 문제와 번호가 같아 건너뜀: ${formatIds(skippedBundledIds)}"
            }
            if (skippedKeptIds.isNotEmpty()) {
                lines += "직접 입력·파일 문제라 그대로 둠: ${formatIds(skippedKeptIds)}"
            }
            if (duplicateInFileIds.isNotEmpty()) {
                lines += "파일 안에서 같은 번호가 또 나와 건너뜀: ${formatIds(duplicateInFileIds)}"
            }
            if (!hasChanges && errors.isEmpty()) {
                lines += "반영할 문제가 없습니다."
            }
            return lines
        }
    }

    fun parse(
        raw: String,
        bundledIds: Set<Int>,
        userIds: Set<Int> = emptySet(),
        origin: String? = null
    ): Preview {
        val text = raw.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return failed("JSON이 비어 있습니다.")
        val root = try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            return failed("JSON 형식이 올바르지 않습니다. 문제 객체 { } 하나 또는 배열 [ ] 이어야 합니다.")
        }
        val array = when {
            root.isJsonArray -> root.asJsonArray
            root.isJsonObject -> JsonArray().apply { add(root) }
            else -> return failed("문제 객체 하나 또는 배열이어야 합니다.")
        }
        if (array.size() == 0) return failed("문제 배열이 비어 있습니다.")

        val toAdd = mutableListOf<Question>()
        val toUpdate = mutableListOf<Question>()
        val skippedBundled = mutableListOf<Int>()
        val duplicateInFile = mutableListOf<Int>()
        val errors = mutableListOf<String>()
        val seen = HashSet<Int>(bundledIds.size + userIds.size + array.size())

        for (index in 0 until array.size()) {
            val element = array[index]
            val label = "${index + 1}번째"
            if (!element.isJsonObject) {
                errors += "$label 항목이 객체가 아닙니다."
                continue
            }
            val obj = element.asJsonObject
            val id = readId(obj.get("id"))
            if (id == null) {
                errors += "$label 문제: id는 1 이상의 정수여야 합니다."
                continue
            }
            val question = readText(obj, "question")
            if (question == null) {
                errors += "id $id: question은 비어 있지 않은 문자열이어야 합니다."
                continue
            }
            val options = readOptions(obj.get("options"))
            if (options == null) {
                errors += "id $id: options는 2개 이상의 비어 있지 않은 문자열 배열이어야 합니다."
                continue
            }
            val answer = readInt(obj.get("answer"))
            if (answer == null || answer !in options.indices) {
                val shown = obj.get("answer")?.toString() ?: "없음"
                errors += "id $id: answer는 0부터 시작하는 정답 번호여야 합니다. 보기가 ${options.size}개이므로 0~${options.size - 1}만 가능합니다. (받은 값: $shown)"
                continue
            }
            val explanation = readOptionalText(obj, "explanation")
            if (explanation == null) {
                errors += "id $id: explanation은 문자열이어야 합니다."
                continue
            }
            val subject = when (val read = readNullableText(obj, "subject")) {
                is OptionalField.Invalid -> {
                    errors += "id $id: subject는 문자열이어야 합니다."
                    continue
                }
                is OptionalField.Value -> read.text
            }
            val source = when (val read = readNullableText(obj, "source")) {
                is OptionalField.Invalid -> {
                    errors += "id $id: source는 문자열이어야 합니다."
                    continue
                }
                is OptionalField.Value -> read.text
            }
            val category = when (val read = readNullableText(obj, "category")) {
                is OptionalField.Invalid -> {
                    errors += "id $id: category는 문자열이어야 합니다."
                    continue
                }
                is OptionalField.Value -> read.text
            }
            val sourceId = when (val read = readNullableText(obj, "sourceId")) {
                is OptionalField.Invalid -> {
                    errors += "id $id: sourceId는 문자열이어야 합니다."
                    continue
                }
                is OptionalField.Value -> read.text
            }
            val core = readCore(obj.get("core"))
            if (core == null) {
                errors += "id $id: core는 true 또는 false 여야 합니다."
                continue
            }
            if (!seen.add(id)) {
                duplicateInFile += id
                continue
            }
            val parsed = Question(
                id = id,
                question = question,
                options = options,
                answer = answer,
                explanation = explanation,
                subject = subject,
                source = source,
                core = core,
                category = category,
                origin = origin,
                sourceId = sourceId
            )
            when {
                id in bundledIds -> skippedBundled += id
                id in userIds -> toUpdate += parsed
                else -> toAdd += parsed
            }
        }
        return Preview(toAdd, toUpdate, skippedBundled, duplicateInFile, errors)
    }

    /** 기본 문제 은행을 앞에 두고, 같은 id의 사용자 문제는 빼 둔다. */
    fun merge(bundled: List<Question>, user: List<Question>): List<Question> {
        val seen = bundled.map { it.id }.toMutableSet()
        val extra = user.filter { seen.add(it.id) }
        return bundled + extra
    }

    /**
     * 인터넷에서 받은 목록으로 맞춘다.
     * origin 이 url 이거나 비어 있는 예전 가져오기만 지우고, 직접 입력·파일 문제는 남긴다.
     */
    fun urlSyncPreview(parsed: Preview, existing: List<Question>): Preview {
        val keptIds = existing
            .filter { it.origin == SourceGroups.ORIGIN_MANUAL || it.origin == SourceGroups.ORIGIN_FILE }
            .map { it.id }
            .toSet()
        val incoming = parsed.toAdd + parsed.toUpdate
        val incomingIds = incoming.map { it.id }.toSet()
        val toAdd = parsed.toAdd.filter { it.id !in keptIds }
        val toUpdate = parsed.toUpdate.filter { it.id !in keptIds }
        val skippedKept = incoming.filter { it.id in keptIds }.map { it.id }
        val toRemove = existing.filter { question ->
            SourceGroups.urlManaged(question) && question.id !in incomingIds
        }
        return parsed.copy(
            toAdd = toAdd,
            toUpdate = toUpdate,
            toRemove = toRemove,
            skippedKeptIds = skippedKept,
            urlSync = true
        )
    }

    private fun failed(message: String) =
        Preview(emptyList(), emptyList(), emptyList(), emptyList(), listOf(message))

    fun formatIds(ids: List<Int>): String {
        if (ids.size <= 12) return ids.joinToString(", ")
        return ids.take(12).joinToString(", ") + " 외 ${ids.size - 12}개"
    }

    private fun readId(element: JsonElement?): Int? {
        val n = readInt(element) ?: return null
        return if (n >= 1) n else null
    }

    private fun readInt(element: JsonElement?): Int? {
        if (element == null || element.isJsonNull || !element.isJsonPrimitive) return null
        val primitive = element.asJsonPrimitive
        if (!primitive.isNumber) return null
        val asDouble = primitive.asDouble
        if (asDouble % 1.0 != 0.0) return null
        val asLong = primitive.asLong
        if (asLong > Int.MAX_VALUE || asLong < Int.MIN_VALUE) return null
        return asLong.toInt()
    }

    private fun readText(obj: JsonObject, key: String): String? {
        val element = obj.get(key) ?: return null
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) return null
        val text = element.asString.trim()
        return text.ifEmpty { null }
    }

    private fun readOptionalText(obj: JsonObject, key: String): String? {
        if (!obj.has(key) || obj.get(key).isJsonNull) return ""
        val element = obj.get(key)
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) return null
        return element.asString.trim()
    }

    private sealed class OptionalField {
        data class Value(val text: String?) : OptionalField()
        data object Invalid : OptionalField()
    }

    private fun readNullableText(obj: JsonObject, key: String): OptionalField {
        if (!obj.has(key) || obj.get(key).isJsonNull) return OptionalField.Value(null)
        val element = obj.get(key)
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isString) return OptionalField.Invalid
        val text = element.asString.trim()
        return OptionalField.Value(text.ifEmpty { null })
    }

    private fun readOptions(element: JsonElement?): List<String>? {
        if (element == null || !element.isJsonArray) return null
        val array = element.asJsonArray
        if (array.size() < 2) return null
        val options = mutableListOf<String>()
        for (item in array) {
            if (!item.isJsonPrimitive || !item.asJsonPrimitive.isString) return null
            val text = item.asString.trim()
            if (text.isEmpty()) return null
            options += text
        }
        return options
    }

    private fun readCore(element: JsonElement?): Boolean? {
        if (element == null || element.isJsonNull) return false
        if (!element.isJsonPrimitive || !element.asJsonPrimitive.isBoolean) return null
        return element.asBoolean
    }
}

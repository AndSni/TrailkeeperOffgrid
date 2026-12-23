package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.google.gson.JsonElement
import com.google.gson.JsonParser

/** One line of a read-only checklist: a heading (value null) or "label: value". */
data class AnswerLine(val label: String, val value: String?) {
    val isHeading: Boolean get() = value == null
}

/** Pure formatting of stored inspection answers (no Android types). */
object InspectionAnswers {
    /** "inlet_clear" -> "Inlet clear". */
    fun readableKey(key: String): String =
        key.replace('_', ' ').trim().replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }

    /** "needs_repair" -> "Condition set to: Needs repair". */
    fun conditionLine(condition: String): String = "Condition set to: ${readableKey(condition)}"

    /** Key -> text. Bad JSON, a non-object, null and blank values give no entry. Never throws. */
    fun parseAnswers(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val obj = runCatching { JsonParser.parseString(json) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in obj.entrySet()) {
            val text = valueText(v)
            if (text.isNotEmpty()) out[k] = text
        }
        return out
    }

    private fun valueText(v: JsonElement): String {
        if (!v.isJsonPrimitive) return ""
        val p = v.asJsonPrimitive
        if (p.isBoolean) return if (p.asBoolean) "Yes" else "No"
        if (p.isNumber) {
            val d = p.asDouble
            return if (d % 1.0 == 0.0 && kotlin.math.abs(d) < 1e15) d.toLong().toString() else p.asString
        }
        return p.asString.trim()
    }

    /**
     * Lines in the field order of the form. A section heading shows only when
     * at least one answer under it shows. Answers with a key that is not in the
     * form come last, with a readable key.
     */
    fun format(fields: List<InspectionFieldDto>, answersJson: String?): List<AnswerLine> {
        val answers = parseAnswers(answersJson)
        if (answers.isEmpty()) return emptyList()
        val out = ArrayList<AnswerLine>()
        var heading: AnswerLine? = null
        val known = HashSet<String>()
        for (f in fields) {
            known.add(f.key)
            val label = f.label?.takeIf { it.isNotBlank() } ?: readableKey(f.key)
            if (f.type == "section") {
                heading = AnswerLine(label, null)
                continue
            }
            val value = answers[f.key] ?: continue
            heading?.let { out.add(it); heading = null }
            out.add(AnswerLine(label, value))
        }
        for ((k, v) in answers) if (k !in known) out.add(AnswerLine(readableKey(k), v))
        return out
    }
}

package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Pure checks for the inspection-form editor (no Android types). */
object InspectionFormRules {
    const val MAX_NAME_CHARS = 80
    const val MAX_FIELDS = 50
    const val MAX_LABEL_CHARS = 120
    const val MAX_TARGET_CHARS = 64
    const val MIN_CHOICES = 2
    const val MAX_CHOICES = 20
    const val MAX_CHOICE_CHARS = 60
    val TYPES = listOf("section", "bool", "number", "choice", "text")

    /** Key from a label: lower case, a-z 0-9 and "_", max 40 chars; "field" if empty. */
    fun slug(label: String): String =
        label.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40).trim('_')
            .ifEmpty { "field" }

    /**
     * Cleans the fields: trims labels and choices, drops choices of non-choice
     * fields, clears "required" on sections, and gives every field a unique
     * key. A key that exists and is unique stays (old answers keep matching);
     * else the key comes from the label, with a number to make it unique.
     */
    fun normalize(fields: List<InspectionFieldDto>): List<InspectionFieldDto> {
        val used = HashSet<String>()
        return fields.map { f ->
            val label = f.label?.trim().orEmpty()
            val wanted = f.key.trim().ifEmpty { slug(label) }
            var key = wanted
            var n = 2
            while (!used.add(key)) key = "${wanted}_${n++}"
            f.copy(
                key = key,
                label = label,
                required = f.required && f.type != "section",
                choices = if (f.type == "choice") f.choices.map { it.trim() } else emptyList(),
            )
        }
    }

    /** An error text, or null when the input is valid. Call on normalized fields. */
    fun check(name: String, targetType: String, fields: List<InspectionFieldDto>): String? {
        if (name.trim().length !in 1..MAX_NAME_CHARS) return "Name must have 1 to 80 characters"
        if (targetType.trim().length !in 1..MAX_TARGET_CHARS) return "Choose the structure type"
        if (fields.size !in 1..MAX_FIELDS) return "A form needs 1 to 50 fields"
        if (fields.map { it.key }.toSet().size != fields.size) return "Field keys must be unique"
        for ((i, f) in fields.withIndex()) {
            val n = i + 1
            if (f.key.isEmpty() || f.key.length > MAX_TARGET_CHARS) return "Field $n has an invalid key"
            if (f.label.orEmpty().length !in 1..MAX_LABEL_CHARS) return "Field $n: label must have 1 to 120 characters"
            if (f.type !in TYPES) return "Field $n has an unknown type"
            if (f.type == "choice") {
                if (f.choices.size !in MIN_CHOICES..MAX_CHOICES) return "Field $n: a choice needs 2 to 20 options"
                if (f.choices.any { it.length !in 1..MAX_CHOICE_CHARS }) {
                    return "Field $n: each option must have 1 to 60 characters"
                }
            } else if (f.choices.isNotEmpty()) {
                return "Field $n: only a choice field has options"
            }
        }
        return null
    }

    /** An error text when the serialized fields are too long to store. */
    fun checkJson(fieldsJson: String): String? =
        if (fieldsJson.length > TextLimits.MAX_JSON_COLUMN_CHARS) "The form is too large" else null

    /** Readable structure type: "any" is "Any structure"; "retaining_wall" is "Retaining wall". */
    fun targetLabel(target: String): String =
        if (target == "any") {
            "Any structure"
        } else {
            target.replace('_', ' ').trim().replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }
        }

    private val gson = Gson()
    private val FIELD_LIST = object : TypeToken<List<InspectionFieldDto>>() {}.type

    /**
     * The one safe parser for a stored fieldsJson. Never throws. Gson can put
     * null into non-null Kotlin fields, so this drops null items and items
     * with a null, blank or too long key or an unknown type, replaces null
     * choices with an empty list, and caps the counts and lengths.
     */
    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS")
    fun parseFields(json: String?): List<InspectionFieldDto> {
        if (json.isNullOrBlank()) return emptyList()
        val raw: List<InspectionFieldDto?> =
            runCatching { gson.fromJson<List<InspectionFieldDto?>>(json, FIELD_LIST) }.getOrNull()
                ?: return emptyList()
        return raw.asSequence().filterNotNull().mapNotNull { f ->
            val key: String? = f.key
            val type: String? = f.type
            if (key == null || key.isBlank() || key.length > MAX_TARGET_CHARS) return@mapNotNull null
            if (type == null || type !in TYPES) return@mapNotNull null
            val choices: List<String?> = f.choices ?: emptyList()
            f.copy(
                label = f.label?.take(MAX_LABEL_CHARS),
                choices = if (type == "choice") {
                    choices.filterNotNull().take(MAX_CHOICES).map { it.take(MAX_CHOICE_CHARS) }
                } else {
                    emptyList()
                },
            )
        }.take(MAX_FIELDS).toList()
    }

    /** Serialized clean fields, or "[]" when the input does not parse. */
    fun cleanJson(json: String?): String = gson.toJson(parseFields(json))
}

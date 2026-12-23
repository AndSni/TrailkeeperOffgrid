package com.asnidev.trailkeeperoffgrid.data.local

import com.asnidev.trailkeeperoffgrid.data.Geo
import com.asnidev.trailkeeperoffgrid.data.InspectionFormRules
import com.asnidev.trailkeeperoffgrid.data.JobTypeRules
import com.asnidev.trailkeeperoffgrid.data.TextLimits
import com.asnidev.trailkeeperoffgrid.data.ZipSafety
import com.asnidev.trailkeeperoffgrid.model.InspectionDto
import com.asnidev.trailkeeperoffgrid.model.InspectionFormDto
import com.asnidev.trailkeeperoffgrid.model.JobTypeDto
import com.asnidev.trailkeeperoffgrid.model.MessageDto
import com.asnidev.trailkeeperoffgrid.model.NotificationDto
import com.asnidev.trailkeeperoffgrid.model.ProjectDto
import com.asnidev.trailkeeperoffgrid.model.ProjectMemberDto
import com.asnidev.trailkeeperoffgrid.model.SegmentWorkDto
import com.asnidev.trailkeeperoffgrid.model.StructureDto
import com.asnidev.trailkeeperoffgrid.model.TrackDto
import com.asnidev.trailkeeperoffgrid.model.TaskDto
import com.asnidev.trailkeeperoffgrid.model.TrailDto
import com.asnidev.trailkeeperoffgrid.model.WorkLogDto
import com.google.gson.Gson

private val gson = Gson()

fun ProjectDto.toEntity() =
    ProjectEntity(
        id = id,
        organisationId = organisationId,
        name = name,
        description = description,
        activity = activity,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun ProjectEntity.toDto() =
    ProjectDto(
        id = id,
        organisationId = organisationId,
        name = name,
        description = description,
        activity = activity,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun TrailDto.toEntity() =
    TrailEntity(
        id = id,
        organisationId = organisationId,
        projectId = null,
        name = name,
        activity = activity,
        difficulty = difficulty,
        status = status,
        source = source,
        lengthM = lengthM,
        geometryJson = geometry?.toString(),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun TaskDto.toEntity() =
    TaskEntity(
        id = id,
        projectId = projectId,
        organisationId = organisationId,
        title = title,
        description = description,
        taskType = taskType,
        priority = priority,
        status = status,
        geometryJson = geometry?.toString(),
        nearestTrailId = nearestTrailId,
        estimateMin = estimateMin,
        assigneeIdsJson = gson.toJson(assigneeIds),
        photosJson = gson.toJson(photos),
        updatedAt = updatedAt,
        createdAt = createdAt,
    )

fun WorkLogDto.toEntity() =
    WorkLogEntity(
        id = id,
        projectId = projectId,
        taskId = taskId,
        trailId = trailId,
        userId = userId,
        minutes = minutes,
        workedOn = workedOn,
        note = note,
        autoFromTask = autoFromTask,
        updatedAt = updatedAt,
    )

fun ProjectMemberDto.toEntity(projectId: String) =
    ProjectMemberEntity(
        projectId = projectId,
        userId = userId,
        email = email,
        name = name,
        projectRole = projectRole,
    )

fun MessageDto.toEntity() =
    MessageEntity(
        id = id,
        projectId = projectId,
        taskId = taskId,
        authorId = authorId,
        body = body,
        mentionedUserIdsJson = gson.toJson(mentionedUserIds),
        createdAt = createdAt,
    )

fun JobTypeDto.toEntity() =
    JobTypeEntity(
        id = id,
        activity = activity,
        key = key,
        label = label,
        unit = unit,
        defaultCrew = defaultCrew,
        expectedRate = expectedRate,
        color = color,
        sortGroup = sortGroup,
    )

fun SegmentWorkDto.toEntity() =
    SegmentWorkEntity(
        id = id,
        projectId = projectId,
        jobTypeId = jobTypeId,
        trailId = trailId,
        quantity = quantity,
        unit = unit,
        quantitySource = quantitySource,
        startedAt = startedAt,
        endedAt = endedAt,
        activeSeconds = activeSeconds,
        crewSize = crewSize,
        equipmentJson = gson.toJson(equipment),
        notes = notes,
        createdById = createdById,
        personHours = personHours,
        rateMinPerUnit = rateMinPerUnit,
        vsExpectedMinPerUnit = vsExpectedMinPerUnit,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun StructureDto.toEntity() =
    StructureEntity(
        id = id,
        organisationId = organisationId,
        projectId = null,
        name = name,
        structureType = structureType,
        status = status,
        geometryJson = geometry?.toString(),
        nearestTrailId = nearestTrailId,
        material = material,
        color = color,
        installedOn = installedOn,
        inspectionIntervalDays = inspectionIntervalDays,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun InspectionFormDto.toEntity() =
    InspectionFormEntity(
        id = id,
        name = name,
        targetType = targetType,
        fieldsJson = gson.toJson(fields),
        version = version,
        isActive = isActive,
    )

fun InspectionDto.toEntity() =
    InspectionEntity(
        id = id,
        projectId = projectId,
        structureId = structureId,
        formId = formId,
        formVersion = formVersion,
        inspectorId = inspectorId,
        inspectedOn = inspectedOn,
        answersJson = answers?.toString() ?: "{}",
        risk = risk,
        condition = condition,
        notes = notes,
    )

fun TrackDto.toEntity() =
    TrackEntity(
        id = id,
        projectId = projectId,
        name = name,
        activity = activity,
        source = source,
        startedAt = startedAt,
        endedAt = endedAt,
        movingSeconds = movingSeconds,
        lengthM = lengthM,
        pointCount = pointCount,
        geometryJson = geometry?.toString(),
        recordedById = recordedById,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

fun NotificationDto.toEntity() =
    NotificationEntity(
        id = id,
        type = type,
        subjectType = subjectType,
        subjectId = subjectId,
        projectId = projectId,
        actorId = actorId,
        body = body,
        createdAt = createdAt,
        readAt = readAt,
    )

// ---- import sanitizers (Backup / ShareBundle) ------------------------------
//
// Gson builds these entities without their constructor, so a field that an
// old backup or share file does not contain is `null` even when the Kotlin
// type is non-null (Kotlin defaults do not apply). Room then fails with an
// NPE or a NOT NULL error. Each `sanitized(now)` below:
//  - returns null for a row without its primary key, or with a primary key
//    longer than TextLimits.MAX_ID_CHARS (the caller drops it),
//  - replaces null in every non-null String column with "",
//  - fills a missing createdAt / updatedAt with the same backfill rules as
//    TrailkeeperDb.MIGRATION_4_5 (fallback: [now], the import time).
//  - replaces a bad or too large geometryJson with null (Geo.checkedGeometry);
//    the row stays.
//  - cuts long text (TextLimits): ids, foreign keys and time stamps to 200
//    chars, names and code-like values to 500, notes and bodies to 64 000; a
//    too long JSON column becomes its empty value ("[]" or "{}").
//  - returns null for a row whose text is larger than TextLimits.MAX_ROW_BYTES
//    (`fitsRow`), so that no row comes near the 2 MB CursorWindow limit.
// The helpers take `String?` on purpose: the null check then really runs,
// although the declared property type is non-null.

private fun nn(v: String?): String = v ?: ""

/** A time stamp: [fallback] when empty, cut to [TextLimits.MAX_ID_CHARS]. */
private fun ts(v: String?, fallback: String): String =
    TextLimits.cap(if (v.isNullOrEmpty()) fallback else v, TextLimits.MAX_ID_CHARS)

/** A nullable id, foreign key or time stamp, cut to [TextLimits.MAX_ID_CHARS]. */
private fun idn(v: String?): String? = v?.let { TextLimits.cap(it, TextLimits.MAX_ID_CHARS) }

/** A non-null foreign key: [nn], cut to [TextLimits.MAX_ID_CHARS]. */
private fun fk(v: String?): String = TextLimits.cap(nn(v), TextLimits.MAX_ID_CHARS)

/** A primary key must be present and not longer than [TextLimits.MAX_ID_CHARS].
 * A cut key could collide with an other row or point to an other photo folder.
 * Keys become folder and file names, so a key must also be one safe path
 * segment (no '/', '\\', NUL or control char, not "." or ".."). */
private fun hasKey(v: String?): Boolean =
    !v.isNullOrEmpty() && v.length <= TextLimits.MAX_ID_CHARS && ZipSafety.isSafePathSegment(v)

/** [nn], cut to [TextLimits.MAX_NAME_CHARS]: titles, names and code-like values. */
private fun nm(v: String?): String = TextLimits.cap(nn(v), TextLimits.MAX_NAME_CHARS)

/** A nullable code-like value, cut to [TextLimits.MAX_NAME_CHARS]. */
private fun nmn(v: String?): String? = v?.let { TextLimits.cap(it, TextLimits.MAX_NAME_CHARS) }

/** [nn], cut to [TextLimits.MAX_TEXT_CHARS]: descriptions, notes, bodies. */
private fun tx(v: String?): String = TextLimits.cap(nn(v), TextLimits.MAX_TEXT_CHARS)

/** A JSON list or object column: [empty] when missing or too long. */
private fun js(v: String?, empty: String): String = TextLimits.capJsonColumn(v, empty)

/** A task id with the report folder prefix could reach a report's photos. */
private fun isReportPrefixed(id: String?): Boolean = id != null && id.startsWith("report-", ignoreCase = true)

fun ProjectEntity.fitsRow() =
    TextLimits.fitsRow(id, organisationId, name, description, activity, status, createdAt, updatedAt)

fun ProjectEntity.sanitized(now: String): ProjectEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = fk(organisationId), name = nm(name), description = tx(description),
        activity = nm(activity), status = nm(status),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

fun TrailEntity.fitsRow() = TextLimits.fitsRow(
    id, organisationId, projectId, name, activity, difficulty, status, source, geometryJson, createdAt, updatedAt,
)

fun TrailEntity.sanitized(now: String): TrailEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = fk(organisationId), projectId = idn(projectId), name = nm(name),
        activity = nm(activity), difficulty = nm(difficulty), status = nm(status), source = nm(source),
        geometryJson = Geo.checkedGeometry(geometryJson),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

fun TaskEntity.fitsRow() = TextLimits.fitsRow(
    id, projectId, organisationId, title, description, taskType, priority, status, geometryJson,
    nearestTrailId, assigneeIdsJson, photosJson, updatedAt, createdAt,
)

fun TaskEntity.sanitized(now: String): TaskEntity? {
    if (!hasKey(id) || isReportPrefixed(id)) return null
    val created = ts(createdAt, ts(updatedAt, now))
    return copy(
        projectId = fk(projectId), organisationId = fk(organisationId), title = nm(title),
        description = tx(description), taskType = nm(taskType), priority = nm(priority),
        status = nm(status), nearestTrailId = idn(nearestTrailId), assigneeIdsJson = js(assigneeIdsJson, "[]"),
        photosJson = TextLimits.capPhotosJson(if (photosJson.isNullOrEmpty()) "[]" else photosJson),
        geometryJson = Geo.checkedGeometry(geometryJson),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

fun WorkLogEntity.fitsRow() =
    TextLimits.fitsRow(id, projectId, taskId, trailId, userId, workedOn, note, updatedAt)

fun WorkLogEntity.sanitized(now: String): WorkLogEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = fk(projectId), taskId = idn(taskId), trailId = idn(trailId), userId = fk(userId),
        workedOn = nm(workedOn), note = tx(note), updatedAt = ts(updatedAt, now),
    ).takeIf { it.fitsRow() }
}

fun ProjectMemberEntity.sanitized(): ProjectMemberEntity? {
    if (!hasKey(projectId) || !hasKey(userId)) return null
    return copy(email = nm(email), name = nm(name), projectRole = nm(projectRole))
}

fun MessageEntity.fitsRow() =
    TextLimits.fitsRow(id, projectId, taskId, authorId, body, mentionedUserIdsJson, createdAt)

fun MessageEntity.sanitized(now: String): MessageEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = fk(projectId), taskId = idn(taskId), authorId = idn(authorId), body = tx(body),
        mentionedUserIdsJson = js(mentionedUserIdsJson, "[]"), createdAt = ts(createdAt, now),
    ).takeIf { it.fitsRow() }
}

fun NotificationEntity.fitsRow() =
    TextLimits.fitsRow(id, type, subjectType, subjectId, projectId, actorId, body, createdAt, readAt)

fun NotificationEntity.sanitized(now: String): NotificationEntity? {
    if (!hasKey(id)) return null
    return copy(
        type = nm(type), subjectType = nm(subjectType), subjectId = fk(subjectId), projectId = idn(projectId),
        actorId = idn(actorId), body = tx(body), createdAt = ts(createdAt, now), readAt = idn(readAt),
    ).takeIf { it.fitsRow() }
}

fun JobTypeEntity.sanitized(): JobTypeEntity? {
    if (!hasKey(id)) return null
    return copy(
        activity = nm(activity), key = nm(key), label = JobTypeRules.cleanLabel(label),
        unit = if (unit in JobTypeRules.UNITS) unit else "hours",
        defaultCrew = defaultCrew.coerceIn(1, 50),
        expectedRate = expectedRate?.takeIf { it.isFinite() && it > 0.0 && it <= 10_000.0 },
        color = nm(color), sortGroup = nm(sortGroup),
    )
}

fun SegmentWorkEntity.fitsRow() = TextLimits.fitsRow(
    id, projectId, jobTypeId, trailId, unit, quantitySource, startedAt, endedAt, equipmentJson, notes,
    createdById, createdAt, updatedAt,
)

fun SegmentWorkEntity.sanitized(now: String): SegmentWorkEntity? {
    if (!hasKey(id)) return null
    val started = ts(startedAt, now)
    val created = ts(createdAt, started)
    return copy(
        projectId = fk(projectId), jobTypeId = idn(jobTypeId), trailId = idn(trailId), unit = nm(unit),
        quantitySource = nm(quantitySource), startedAt = started, endedAt = idn(endedAt),
        equipmentJson = js(equipmentJson, "[]"), notes = tx(notes), createdById = idn(createdById),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

fun StructureEntity.fitsRow() = TextLimits.fitsRow(
    id, organisationId, projectId, name, structureType, status, geometryJson, nearestTrailId, material,
    color, installedOn, notes, createdAt, updatedAt,
)

fun StructureEntity.sanitized(now: String): StructureEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = fk(organisationId), projectId = idn(projectId), name = nm(name),
        structureType = TextLimits.cap(if (structureType.isNullOrEmpty()) "other" else structureType, TextLimits.MAX_NAME_CHARS),
        status = nm(status), nearestTrailId = idn(nearestTrailId), material = nm(material),
        color = nm(color), installedOn = idn(installedOn), notes = tx(notes),
        geometryJson = Geo.checkedGeometry(geometryJson),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

/** The slug rule for a type key (same shape as `LocalStore.slugifyTypeKey` output). */
private val TYPE_KEY_RE = Regex("^[a-z0-9_]{1,64}$")

fun isValidTypeKey(key: String?): Boolean = key != null && TYPE_KEY_RE.matches(key)

const val MAX_TYPE_SORT_ORDER = 100_000

/** Drops a row with a blank or non-slug key; clamps sortOrder to 0..[MAX_TYPE_SORT_ORDER]. */
fun StructureTypeEntity.sanitized(): StructureTypeEntity? {
    // Gson can put null into a non-null Kotlin field.
    @Suppress("SENSELESS_COMPARISON")
    if (key == null || !isValidTypeKey(key)) return null
    return copy(sortOrder = sortOrder.coerceIn(0, MAX_TYPE_SORT_ORDER))
}

fun InspectionFormEntity.fitsRow() = TextLimits.fitsRow(id, name, targetType, fieldsJson)

fun InspectionFormEntity.sanitized(): InspectionFormEntity? {
    if (!hasKey(id)) return null
    return copy(name = nm(name), targetType = nm(targetType), fieldsJson = InspectionFormRules.cleanJson(js(fieldsJson, "[]")))
        .takeIf { it.fitsRow() }
}

fun InspectionEntity.fitsRow() = TextLimits.fitsRow(
    id, projectId, structureId, formId, inspectorId, inspectedOn, answersJson, risk, condition, notes,
)

fun InspectionEntity.sanitized(now: String): InspectionEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = fk(projectId), structureId = fk(structureId), formId = idn(formId),
        inspectorId = idn(inspectorId), inspectedOn = ts(inspectedOn, now),
        answersJson = js(answersJson, "{}"), risk = nmn(risk), condition = nmn(condition), notes = tx(notes),
    ).takeIf { it.fitsRow() }
}

fun TrailReportEntity.fitsRow() = TextLimits.fitsRow(
    id, organisationId, projectId, status, kind, severity, note, geometryJson, nearestTrailId, photosJson,
    reportedById, createdAt, resolvedAt, updatedAt,
)

fun TrailReportEntity.sanitized(now: String): TrailReportEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    val resolved = idn(resolvedAt)
    return copy(
        organisationId = fk(organisationId), projectId = idn(projectId), status = nm(status), kind = nm(kind),
        severity = nm(severity), note = tx(note), nearestTrailId = idn(nearestTrailId),
        photosJson = TextLimits.capPhotosJson(if (photosJson.isNullOrEmpty()) "[]" else photosJson),
        geometryJson = Geo.checkedGeometry(geometryJson), reportedById = idn(reportedById),
        createdAt = created, resolvedAt = resolved, updatedAt = ts(updatedAt, resolved ?: created),
    ).takeIf { it.fitsRow() }
}

fun TrackEntity.fitsRow() = TextLimits.fitsRow(
    id, projectId, name, activity, source, startedAt, endedAt, geometryJson, recordedById, createdAt, updatedAt,
)

fun TrackEntity.sanitized(now: String): TrackEntity? {
    if (!hasKey(id)) return null
    val started = idn(startedAt)
    val created = ts(createdAt, ts(started, now))
    return copy(
        projectId = fk(projectId), name = nm(name), activity = nm(activity), source = nm(source),
        startedAt = started, endedAt = idn(endedAt), recordedById = idn(recordedById),
        geometryJson = Geo.checkedGeometry(geometryJson),
        createdAt = created, updatedAt = ts(updatedAt, created),
    ).takeIf { it.fitsRow() }
}

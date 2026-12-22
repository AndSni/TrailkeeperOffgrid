package com.asnidev.trailkeeperoffgrid.data.local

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
//  - returns null for a row without its primary key (the caller drops it),
//  - replaces null in every non-null String column with "",
//  - fills a missing createdAt / updatedAt with the same backfill rules as
//    TrailkeeperDb.MIGRATION_4_5 (fallback: [now], the import time).
// The helpers take `String?` on purpose: the null check then really runs,
// although the declared property type is non-null.

private fun nn(v: String?): String = v ?: ""

private fun ts(v: String?, fallback: String): String = if (v.isNullOrEmpty()) fallback else v

private fun hasKey(v: String?): Boolean = !v.isNullOrEmpty()

fun ProjectEntity.sanitized(now: String): ProjectEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = nn(organisationId), name = nn(name), description = nn(description),
        activity = nn(activity), status = nn(status),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
}

fun TrailEntity.sanitized(now: String): TrailEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = nn(organisationId), name = nn(name), activity = nn(activity),
        difficulty = nn(difficulty), status = nn(status), source = nn(source),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
}

fun TaskEntity.sanitized(now: String): TaskEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, ts(updatedAt, now))
    return copy(
        projectId = nn(projectId), organisationId = nn(organisationId), title = nn(title),
        description = nn(description), taskType = nn(taskType), priority = nn(priority),
        status = nn(status), assigneeIdsJson = ts(assigneeIdsJson, "[]"),
        photosJson = ts(photosJson, "[]"),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
}

fun WorkLogEntity.sanitized(now: String): WorkLogEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = nn(projectId), userId = nn(userId), workedOn = nn(workedOn), note = nn(note),
        updatedAt = ts(updatedAt, now),
    )
}

fun ProjectMemberEntity.sanitized(): ProjectMemberEntity? {
    if (!hasKey(projectId) || !hasKey(userId)) return null
    return copy(email = nn(email), name = nn(name), projectRole = nn(projectRole))
}

fun MessageEntity.sanitized(now: String): MessageEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = nn(projectId), body = nn(body),
        mentionedUserIdsJson = ts(mentionedUserIdsJson, "[]"), createdAt = ts(createdAt, now),
    )
}

fun NotificationEntity.sanitized(now: String): NotificationEntity? {
    if (!hasKey(id)) return null
    return copy(
        type = nn(type), subjectType = nn(subjectType), subjectId = nn(subjectId), body = nn(body),
        createdAt = ts(createdAt, now),
    )
}

fun JobTypeEntity.sanitized(): JobTypeEntity? {
    if (!hasKey(id)) return null
    return copy(
        activity = nn(activity), key = nn(key), label = nn(label), unit = ts(unit, "hours"),
        color = nn(color), sortGroup = nn(sortGroup),
    )
}

fun SegmentWorkEntity.sanitized(now: String): SegmentWorkEntity? {
    if (!hasKey(id)) return null
    val started = ts(startedAt, now)
    val created = ts(createdAt, started)
    return copy(
        projectId = nn(projectId), unit = nn(unit), quantitySource = nn(quantitySource),
        startedAt = started, equipmentJson = ts(equipmentJson, "[]"), notes = nn(notes),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
}

fun StructureEntity.sanitized(now: String): StructureEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = nn(organisationId), name = nn(name),
        structureType = ts(structureType, "other"), status = nn(status), material = nn(material),
        color = nn(color), notes = nn(notes),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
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

fun InspectionFormEntity.sanitized(): InspectionFormEntity? {
    if (!hasKey(id)) return null
    return copy(name = nn(name), targetType = nn(targetType), fieldsJson = ts(fieldsJson, "[]"))
}

fun InspectionEntity.sanitized(now: String): InspectionEntity? {
    if (!hasKey(id)) return null
    return copy(
        projectId = nn(projectId), structureId = nn(structureId), inspectedOn = ts(inspectedOn, now),
        answersJson = ts(answersJson, "{}"), notes = nn(notes),
    )
}

fun TrailReportEntity.sanitized(now: String): TrailReportEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, now)
    return copy(
        organisationId = nn(organisationId), status = nn(status), kind = nn(kind),
        severity = nn(severity), note = nn(note), photosJson = ts(photosJson, "[]"),
        createdAt = created, updatedAt = ts(updatedAt, resolvedAt ?: created),
    )
}

fun TrackEntity.sanitized(now: String): TrackEntity? {
    if (!hasKey(id)) return null
    val created = ts(createdAt, ts(startedAt, now))
    return copy(
        projectId = nn(projectId), name = nn(name), activity = nn(activity), source = nn(source),
        createdAt = created, updatedAt = ts(updatedAt, created),
    )
}

package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.google.gson.Gson

/**
 * The forms that [LocalStore] adds once (flag in [FormSeedPrefs]). Fixed ids
 * and version 1. The user can edit or delete them in Settings.
 */
object DefaultInspectionForms {
    private fun section(label: String) = InspectionFieldDto(key = "", label = label, type = "section")
    private fun yesNo(label: String) = InspectionFieldDto(key = "", label = label, type = "bool")
    private fun number(label: String) = InspectionFieldDto(key = "", label = label, type = "number")
    private fun choice(label: String, vararg options: String) =
        InspectionFieldDto(key = "", label = label, type = "choice", choices = options.toList())

    private fun form(id: String, name: String, target: String, vararg fields: InspectionFieldDto) =
        Triple(id, name, target) to InspectionFormRules.normalize(fields.toList())

    private fun defs() = listOf(
        form(
            "default-culvert", "Culvert", "culvert",
            section("Inlet"),
            yesNo("Inlet clear"),
            choice("Inlet condition", "Good", "Partly blocked", "Blocked"),
            section("Outlet"),
            yesNo("Outlet clear"),
            yesNo("Erosion at outlet"),
            choice("Pipe condition", "Good", "Dented", "Rusted through", "Collapsed"),
            number("Water depth (cm)"),
        ),
        form(
            "default-bridge", "Bridge", "bridge",
            yesNo("Deck boards secure"),
            yesNo("Railings secure"),
            choice("Rot in stringers", "None", "Some", "Severe"),
            yesNo("Erosion at abutments"),
            yesNo("Signs in place"),
        ),
        form(
            "default-drainage", "Drainage", "any",
            number("Features checked"),
            choice("Features that work", "All", "Most", "Few", "None"),
            yesNo("Sediment build-up"),
            yesNo("Needs cleaning"),
        ),
        form(
            "default-general", "General structure", "any",
            choice("Overall condition", "Good", "Fair", "Poor"),
            yesNo("Safety hazard"),
        ),
    )

    fun seed(): List<InspectionFormEntity> {
        val gson = Gson()
        return defs().map { (head, fields) ->
            InspectionFormEntity(
                id = head.first,
                name = head.second,
                targetType = head.third,
                fieldsJson = gson.toJson(fields),
                version = 1,
                isActive = true,
            )
        }
    }

    /** Name, target and fields of each default form, for the rules test. */
    fun definitions(): List<Triple<String, String, List<InspectionFieldDto>>> =
        defs().map { (head, fields) -> Triple(head.second, head.third, fields) }
}

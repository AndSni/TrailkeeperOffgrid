package com.asnidev.trailkeeperoffgrid.ui.structures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asnidev.trailkeeperoffgrid.data.Identity
import com.asnidev.trailkeeperoffgrid.data.LocalStore
import com.asnidev.trailkeeperoffgrid.data.local.InspectionEntity
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.model.InspectionCreateRequest
import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.asnidev.trailkeeperoffgrid.model.StructureCreateRequest
import com.asnidev.trailkeeperoffgrid.model.StructurePatchRequest
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

val STRUCTURE_STATUSES = listOf("good", "monitor", "needs_repair", "failed", "decommissioned")
val INSPECTION_RISKS = listOf("low", "medium", "high", "critical")
// "" = client default; the rest are picker presets.
val STRUCTURE_COLORS = listOf("", "#2F6D7A", "#4C6B3C", "#B7791F", "#B23B3B", "#8A6A4A", "#5C6450")

private val gson = Gson()
private val FIELD_LIST = object : TypeToken<List<InspectionFieldDto>>() {}.type

fun formFields(form: InspectionFormEntity): List<InspectionFieldDto> =
    com.asnidev.trailkeeperoffgrid.data.InspectionFormRules.parseFields(form.fieldsJson)

/**
 * Structure inventory + inspection capture for one project (BLUEPRINT sec 3).
 * Structures and forms are org-wide Room flows; inspections are per-project.
 * Creating a structure or an inspection is online-only for now.
 */
class StructuresViewModel(private val projectId: String) : ViewModel() {
    private val db = TrailkeeperDb.db
    private val orgId = Identity.currentOrgId()

    val structures: StateFlow<List<StructureEntity>> =
        db.structureDao().observeForOrg(orgId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val structureTypes: StateFlow<List<StructureTypeEntity>> =
        db.structureTypeDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val forms: StateFlow<List<InspectionFormEntity>> =
        db.inspectionFormDao()
            .observeAll()
            .map { list -> list.filter { it.isActive } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All forms, inactive too: an old inspection still shows its answers. */
    val allForms: StateFlow<List<InspectionFormEntity>> =
        db.inspectionFormDao()
            .observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val inspections: StateFlow<List<InspectionEntity>> =
        db.inspectionDao()
            .observeForProject(projectId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addStructureType(label: String, onAdded: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { LocalStore.ensureStructureType(label) }
                .onSuccess(onAdded)
                .onFailure { e -> _message.value = e.message ?: "Couldn't add the type" }
        }
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _savedStructureId = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Id of the structure just created or edited (the list scrolls to it). */
    val savedStructureId: SharedFlow<String> = _savedStructureId.asSharedFlow()

    fun addStructure(
        name: String,
        type: String,
        material: String,
        notes: String,
        color: String,
        lat: Double?,
        lon: Double?,
    ) {
        _saving.value = true
        viewModelScope.launch {
            runCatching {
                LocalStore.createStructure(
                    StructureCreateRequest(
                        name = name.trim(),
                        structureType = type,
                        projectId = projectId,
                        material = material.trim(),
                        notes = notes.trim(),
                        color = color,
                        lat = lat,
                        lon = lon,
                    )
                )
            }
                .onSuccess { _savedStructureId.tryEmit(it) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't create the structure" }
            _saving.value = false
        }
    }

    fun patchStructure(id: String, req: StructurePatchRequest) {
        viewModelScope.launch {
            runCatching { LocalStore.updateStructure(id, req) }
                .onSuccess { _savedStructureId.tryEmit(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't update the structure" }
        }
    }

    fun setStructureStatus(id: String, status: String) {
        viewModelScope.launch {
            runCatching { LocalStore.updateStructure(id, StructurePatchRequest(status = status)) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't update the structure" }
        }
    }

    fun moveStructure(id: String, lat: Double, lon: Double) {
        viewModelScope.launch {
            runCatching {
                LocalStore.updateStructure(id, StructurePatchRequest(lat = lat, lon = lon))
            }
                .onFailure { e -> _message.value = e.message ?: "Couldn't move the structure" }
        }
    }

    /** Manually attach/detach a structure that predates the `projectId`
     * field (or was created elsewhere) to/from this project - see
     * [LocalStore.setStructureProject]. */
    fun setStructureProject(id: String, inThisProject: Boolean) {
        viewModelScope.launch {
            runCatching { LocalStore.setStructureProject(id, if (inThisProject) projectId else null) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't update the structure" }
        }
    }

    fun deleteStructure(id: String) {
        viewModelScope.launch {
            runCatching { LocalStore.deleteStructure(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't delete the structure" }
        }
    }

    fun logInspection(
        structureId: String,
        formId: String?,
        answers: Map<String, Any?>,
        risk: String?,
        condition: String?,
        notes: String,
        onDone: () -> Unit,
    ) {
        _saving.value = true
        viewModelScope.launch {
            runCatching {
                LocalStore.createInspection(
                    InspectionCreateRequest(
                        projectId = projectId,
                        structureId = structureId,
                        formId = formId,
                        answers = answers,
                        risk = risk,
                        condition = condition,
                        notes = notes.trim(),
                    )
                )
            }
                .onSuccess { onDone() }
                .onFailure { e -> _message.value = e.message ?: "Couldn't save the inspection" }
            _saving.value = false
        }
    }

    fun editInspection(id: String, risk: String?, condition: String?, notes: String) {
        viewModelScope.launch {
            runCatching { LocalStore.updateInspection(id, risk, condition, notes) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't update the inspection" }
        }
    }

    fun deleteInspection(id: String) {
        viewModelScope.launch {
            runCatching { LocalStore.deleteInspection(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't delete the inspection" }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}

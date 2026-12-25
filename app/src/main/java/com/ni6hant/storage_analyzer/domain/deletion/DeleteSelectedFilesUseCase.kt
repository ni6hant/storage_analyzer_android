package com.ni6hant.storage_analyzer.domain.deletion

import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionTarget

enum class HandleValidation { VALID, MISSING, NOT_A_FILE, UNSUPPORTED }

/** Platform boundary for deletion. Implementations must re-check access themselves. */
interface DeletionPort {
    fun capability(target: DeletionTarget): AccessCapability

    /** Confirms that the opaque handle still points to an item with the selected identity. */
    suspend fun validate(target: DeletionTarget): HandleValidation

    /**
     * Deletes exactly these targets. A directory target is deleted with all of
     * its contents, and only where the provider supports folder deletion.
     */
    suspend fun delete(targets: List<DeletionTarget>): List<DeletionOutcome>
}

data class DeletionPlan(
    val accepted: List<DeletionTarget>,
    val rejected: List<DeletionOutcome>
)

/**
 * Explicit deletion use case (FR-012, FR-013, SEC-004, SEC-005). Separate from
 * scanning. It validates each exact handle and current capability, and it never
 * invents a success that the provider did not confirm.
 */
class DeleteSelectedFilesUseCase(private val port: DeletionPort) {

    suspend fun prepare(targets: List<DeletionTarget>): DeletionPlan {
        val accepted = mutableListOf<DeletionTarget>()
        val rejected = mutableListOf<DeletionOutcome>()
        for (target in targets.distinctBy { it.entryId }) {
            val capability = port.capability(target)
            if (!capability.granted || !capability.readable) {
                rejected += DeletionOutcome(target, DeleteStatus.DENIED, "Access is not granted for this location.")
                continue
            }
            if (!capability.deletable) {
                rejected += DeletionOutcome(target, DeleteStatus.UNSUPPORTED, "This source does not allow deletion with the current access.")
                continue
            }
            when (port.validate(target)) {
                HandleValidation.VALID -> accepted += target
                HandleValidation.MISSING ->
                    rejected += DeletionOutcome(target, DeleteStatus.FAILED, "The item no longer exists.")
                HandleValidation.NOT_A_FILE ->
                    rejected += DeletionOutcome(target, DeleteStatus.SKIPPED, "The item changed since the scan. Rescan first.")
                HandleValidation.UNSUPPORTED ->
                    rejected += DeletionOutcome(target, DeleteStatus.UNSUPPORTED, "This item cannot be deleted with the current access.")
            }
        }
        return DeletionPlan(accepted, rejected)
    }

    suspend fun execute(accepted: List<DeletionTarget>): List<DeletionOutcome> {
        if (accepted.isEmpty()) return emptyList()
        val runnable = mutableListOf<DeletionTarget>()
        val rejected = mutableListOf<DeletionOutcome>()
        for (target in accepted.distinctBy { it.entryId }) {
            val capability = port.capability(target)
            if (!capability.granted || !capability.readable || !capability.deletable) {
                rejected += DeletionOutcome(target, DeleteStatus.DENIED, "Access was revoked before deletion.")
            } else {
                runnable += target
            }
        }
        val providerOutcomes = if (runnable.isEmpty()) emptyList() else port.delete(runnable)
        val byId = providerOutcomes.associateBy { it.target.entryId }
        val completed = runnable.map { target ->
            byId[target.entryId] ?: DeletionOutcome(target, DeleteStatus.FAILED, "Deletion did not run.")
        }
        return rejected + completed
    }
}

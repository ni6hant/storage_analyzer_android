package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.domain.deletion.DeleteSelectedFilesUseCase
import com.ni6hant.storage_analyzer.domain.deletion.DeletionPort
import com.ni6hant.storage_analyzer.domain.deletion.HandleValidation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-012, FR-013, SEC-004, SEC-005: selection validation and honest outcomes. */
class DeleteSelectedFilesUseCaseTest {

    private class FakePort(
        var capability: AccessCapability = AccessCapability(SourceType.SAF, true, true, true, "ok", ""),
        var validation: HandleValidation = HandleValidation.VALID,
        var outcomeFor: (DeletionTarget) -> DeletionOutcome = { DeletionOutcome(it, DeleteStatus.DELETED, "Deleted.") }
    ) : DeletionPort {
        val deleteCalls = mutableListOf<List<DeletionTarget>>()

        override fun capability(target: DeletionTarget): AccessCapability = capability

        override suspend fun validate(target: DeletionTarget): HandleValidation = validation

        override suspend fun delete(targets: List<DeletionTarget>): List<DeletionOutcome> {
            deleteCalls += targets
            return targets.map(outcomeFor)
        }
    }

    private fun target(id: String, size: Long? = 100L, source: SourceType = SourceType.SAF) = DeletionTarget(
        sessionId = "s1",
        entryId = id,
        name = "file_$id.bin",
        handle = "handle_$id",
        sizeBytes = size,
        sourceType = source,
        locationKey = "tree"
    )

    @Test
    fun prepareRejectsDeniedUnsupportedAndInvalidHandles() = runTest {
        val port = FakePort()
        val useCase = DeleteSelectedFilesUseCase(port)

        port.capability = AccessCapability(SourceType.SAF, false, false, false, "no", "")
        assertEquals(DeleteStatus.DENIED, useCase.prepare(listOf(target("a"))).rejected.single().status)

        port.capability = AccessCapability(SourceType.SAF, true, true, false, "read only", "")
        assertEquals(DeleteStatus.UNSUPPORTED, useCase.prepare(listOf(target("b"))).rejected.single().status)

        port.capability = AccessCapability(SourceType.SAF, true, true, true, "ok", "")
        port.validation = HandleValidation.NOT_A_FILE
        assertEquals(DeleteStatus.SKIPPED, useCase.prepare(listOf(target("c"))).rejected.single().status)

        port.validation = HandleValidation.MISSING
        assertEquals(DeleteStatus.FAILED, useCase.prepare(listOf(target("d"))).rejected.single().status)

        port.validation = HandleValidation.VALID
        val plan = useCase.prepare(listOf(target("e"), target("e")))
        assertEquals(1, plan.accepted.size)
        assertTrue(plan.rejected.isEmpty())
    }

    @Test
    fun executeRechecksCapabilityBeforeDeleting() = runTest {
        val port = FakePort()
        val useCase = DeleteSelectedFilesUseCase(port)
        val plan = useCase.prepare(listOf(target("a")))
        assertEquals(1, plan.accepted.size)

        port.capability = AccessCapability(SourceType.SAF, false, false, false, "revoked", "")
        val outcomes = useCase.execute(plan.accepted)
        assertEquals(1, outcomes.size)
        assertEquals(DeleteStatus.DENIED, outcomes.first().status)
        assertTrue(port.deleteCalls.isEmpty())
    }

    @Test
    fun executePassesExactTargetsAndKeepsPartialFailures() = runTest {
        val port = FakePort(
            outcomeFor = { t ->
                if (t.entryId == "a") DeletionOutcome(t, DeleteStatus.DELETED, "Deleted.")
                else DeletionOutcome(t, DeleteStatus.DENIED, "The system denied deletion.")
            }
        )
        val useCase = DeleteSelectedFilesUseCase(port)
        val targets = listOf(target("a"), target("b"))
        val outcomes = useCase.execute(targets)
        assertEquals(2, outcomes.size)
        assertEquals(DeleteStatus.DELETED, outcomes.first { it.target.entryId == "a" }.status)
        assertEquals(DeleteStatus.DENIED, outcomes.first { it.target.entryId == "b" }.status)
        assertEquals(listOf("a", "b"), port.deleteCalls.single().map { it.entryId })
    }

    @Test
    fun missingProviderOutcomeIsReportedAsFailureNotSuccess() = runTest {
        val port = object : DeletionPort {
            override fun capability(target: DeletionTarget) = AccessCapability(SourceType.SAF, true, true, true, "ok", "")
            override suspend fun validate(target: DeletionTarget) = HandleValidation.VALID
            override suspend fun delete(targets: List<DeletionTarget>): List<DeletionOutcome> = emptyList()
        }
        val useCase = DeleteSelectedFilesUseCase(port)
        val outcomes = useCase.execute(listOf(target("a")))
        assertEquals(1, outcomes.size)
        assertEquals(DeleteStatus.FAILED, outcomes.single().status)
        assertFalse(outcomes.any { it.status == DeleteStatus.DELETED })
    }

    @Test
    fun folderTargetIsPreparedAndPassedToPortWithDirectoryFlag() = runTest {
        val port = FakePort()
        val useCase = DeleteSelectedFilesUseCase(port)
        val folder = target("dir", source = SourceType.ALL_FILES).copy(
            name = "TestFolder",
            isDirectory = true
        )
        val plan = useCase.prepare(listOf(folder))
        assertEquals(1, plan.accepted.size)
        assertTrue(plan.accepted.single().isDirectory)
        val outcomes = useCase.execute(plan.accepted)
        assertEquals(DeleteStatus.DELETED, outcomes.single().status)
        assertTrue(port.deleteCalls.single().single().isDirectory)
    }

    @Test
    fun executeWithEmptyAcceptedDoesNothing() = runTest {
        val port = FakePort()
        val useCase = DeleteSelectedFilesUseCase(port)
        assertTrue(useCase.execute(emptyList()).isEmpty())
        assertTrue(port.deleteCalls.isEmpty())
    }
}

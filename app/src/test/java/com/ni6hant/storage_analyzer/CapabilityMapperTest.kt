package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.domain.access.CapabilityMapper
import com.ni6hant.storage_analyzer.domain.access.PlatformAccessState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-007, FR-009, FR-020, SEC-002: capability mapping and least privilege. */
class CapabilityMapperTest {

    @Test
    fun safReadOnlyIsNotDeletable() {
        val capability = CapabilityMapper.safCapabilityForTree(readGranted = true, writeGranted = false, sdkInt = 34)
        assertTrue(capability.granted)
        assertTrue(capability.readable)
        assertFalse(capability.deletable)
    }

    @Test
    fun safReadWriteIsDeletable() {
        val capability = CapabilityMapper.safCapabilityForTree(readGranted = true, writeGranted = true, sdkInt = 34)
        assertTrue(capability.granted)
        assertTrue(capability.deletable)
    }

    @Test
    fun safNoGrantIsNeitherReadableNorDeletable() {
        val capability = CapabilityMapper.safCapabilityForTree(readGranted = false, writeGranted = true, sdkInt = 34)
        assertFalse(capability.granted)
        assertFalse(capability.readable)
        assertFalse(capability.deletable)
    }

    @Test
    fun mediaDeletionRequiresAndroid11AndPermission() {
        val granted = CapabilityMapper.map(
            SourceType.MEDIA_STORE,
            PlatformAccessState(sdkInt = 34, safRead = false, safWrite = false, mediaRead = true, allFiles = false)
        )
        assertTrue(granted.granted)
        assertTrue(granted.deletable)

        val oldAndroid = CapabilityMapper.map(
            SourceType.MEDIA_STORE,
            PlatformAccessState(sdkInt = 29, safRead = false, safWrite = false, mediaRead = true, allFiles = false)
        )
        assertTrue(oldAndroid.granted)
        assertFalse(oldAndroid.deletable)

        val noPermission = CapabilityMapper.map(
            SourceType.MEDIA_STORE,
            PlatformAccessState(sdkInt = 34, safRead = false, safWrite = false, mediaRead = false, allFiles = true)
        )
        assertFalse(noPermission.granted)
        assertFalse(noPermission.deletable)
    }

    @Test
    fun allFilesRequiresAndroid11() {
        val oldAndroid = CapabilityMapper.map(
            SourceType.ALL_FILES,
            PlatformAccessState(sdkInt = 29, safRead = false, safWrite = false, mediaRead = false, allFiles = true)
        )
        assertFalse(oldAndroid.granted)
        assertFalse(oldAndroid.readable)

        val modern = CapabilityMapper.map(
            SourceType.ALL_FILES,
            PlatformAccessState(sdkInt = 30, safRead = false, safWrite = false, mediaRead = false, allFiles = true)
        )
        assertTrue(modern.granted)
        assertTrue(modern.readable)
        assertTrue(modern.deletable)

        val denied = CapabilityMapper.map(
            SourceType.ALL_FILES,
            PlatformAccessState(sdkInt = 30, safRead = false, safWrite = false, mediaRead = false, allFiles = false)
        )
        assertFalse(denied.granted)
        assertEquals("All files access not granted", denied.summary)
    }
}

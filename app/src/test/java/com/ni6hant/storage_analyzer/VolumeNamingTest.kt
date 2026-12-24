package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.data.storage.volumeDisplayName
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeNamingTest {

    @Test
    fun primaryVolumeIsInternalStorage() {
        assertEquals("Internal Storage", volumeDisplayName(isPrimary = true, description = "Internal shared storage", removable = false))
    }

    @Test
    fun sdCardDescriptionBecomesSdCard() {
        assertEquals("SD Card", volumeDisplayName(isPrimary = false, description = "SanDisk SD card", removable = true))
    }

    @Test
    fun usbDescriptionBecomesUsb() {
        assertEquals("USB", volumeDisplayName(isPrimary = false, description = "USB drive", removable = true))
    }

    @Test
    fun otherDescriptionIsKept() {
        assertEquals("Portable drive", volumeDisplayName(isPrimary = false, description = "Portable drive", removable = true))
    }

    @Test
    fun missingDescriptionFallsBackByRemovableFlag() {
        assertEquals("Removable Storage", volumeDisplayName(isPrimary = false, description = " ", removable = true))
        assertEquals("Storage", volumeDisplayName(isPrimary = false, description = null, removable = false))
    }
}

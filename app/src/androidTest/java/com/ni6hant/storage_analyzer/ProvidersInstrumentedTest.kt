package com.ni6hant.storage_analyzer

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.data.storage.FileSystemStorage
import com.ni6hant.storage_analyzer.data.storage.MediaStoreStorage
import com.ni6hant.storage_analyzer.data.storage.SafStorage
import com.ni6hant.storage_analyzer.domain.deletion.HandleValidation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** FR-008, FR-009, FR-010, SEC-008, SEC-010, AT-014: provider boundary behavior on device. */
@RunWith(AndroidJUnit4::class)
class ProvidersInstrumentedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun mediaStoreRootAndListingNeverThrow() = runBlocking {
        val storage = MediaStoreStorage(context)
        val root = storage.readRoot(MediaStoreStorage.DIR_PREFIX, "Indexed media")
        assertEquals(EntryKind.DIRECTORY, root.kind)
        assertEquals(MediaStoreStorage.DIR_PREFIX, root.handle)
        // Without media permission Android may deny access or return an empty index.
        // In both cases the provider must return a listing, not crash.
        val listing = storage.listChildren(root)
        assertNotNull(listing)
        if (listing.accessLost) assertTrue(listing.issues.isNotEmpty())
    }

    @Test
    fun safRejectsHandlesOutsideGrantedTree() = runBlocking {
        val treeUri = Uri.parse("content://com.example.documents/tree/primary%3ADownload")
        val storage = SafStorage(context, treeUri)
        assertNotEquals(
            HandleValidation.VALID,
            storage.validateFile("content://com.example.documents/document/other", "file.txt")
        )
        val target = DeletionTarget(
            sessionId = "s",
            entryId = "e",
            name = "file.txt",
            handle = "content://com.example.documents/document/other",
            sizeBytes = 10L,
            sourceType = SourceType.SAF,
            locationKey = treeUri.toString()
        )
        val outcome = storage.deleteFile(target)
        assertNotEquals(DeleteStatus.DELETED, outcome.status)
    }

    @Test
    fun filesystemProviderRequiresGrantedAllFilesAccess() = runBlocking {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@runBlocking
        if (Environment.isExternalStorageManager()) return@runBlocking
        val rootPath = Environment.getExternalStorageDirectory().absolutePath
        val storage = FileSystemStorage(context, rootPath)
        try {
            storage.readRoot(rootPath, "Shared")
            fail("readRoot must fail when All files access is not granted")
        } catch (_: SecurityException) {
            // Expected.
        }
        assertEquals(
            HandleValidation.UNSUPPORTED,
            FileSystemStorage.validation(rootPath, File(context.filesDir, "probe.txt").absolutePath, "probe.txt")
        )
    }
}

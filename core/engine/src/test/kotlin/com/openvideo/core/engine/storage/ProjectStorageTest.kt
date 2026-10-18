package com.openvideo.core.engine.storage

import com.openvideo.core.model.Clip
import com.openvideo.core.model.Project
import com.openvideo.core.model.Track
import com.openvideo.core.model.TrackKind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ProjectStorageTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun storage() = ProjectStorage(temporary.root)

    @Test fun replacementAndRenamingLeaveNoTemporaryFiles() {
        val store = storage()
        val project = Project(id = "a", name = "First")
        store.save(project)
        store.save(project.copy(name = "Second"))
        assertEquals("Second", store.loadById(project.id)?.name)
        assertEquals("Renamed", store.rename(project.id, " Renamed ").name)
        assertEquals(1, File(temporary.root, "projects").listFiles()!!.size)
    }

    @Test fun savedProjectsExplicitlyPreserveDefaultsAndCreationTime() {
        val store = storage()
        val project = Project(name = "Created now")
        val saved = store.save(project).readText()
        assertTrue(saved.contains("\"createdAtMillis\": ${project.createdAtMillis}"))
        assertTrue(saved.contains("\"frameRate\": 30"))
        assertEquals(project, store.loadById(project.id))
    }

    @Test fun duplicateTrashAndRestoreNeverChangeSourceMedia() {
        val source = temporary.newFile("source.mp4").apply { writeText("synthetic source") }
        val project = Project(name = "Original", tracks = listOf(Track(kind = TrackKind.VIDEO,
            clips = listOf(Clip(sourceUri = source.toURI().toString(), sourceInMicros = 10,
                sourceOutMicros = 20, timelineStartMicros = 0)))))
        val store = storage()
        store.save(project)
        val copy = store.duplicate(project.id)
        assertNotEquals(project.id, copy.id)
        assertEquals(project.tracks, copy.tracks)
        store.moveToTrash(project.id)
        assertNull(store.loadById(project.id))
        assertEquals(project.id, store.trashSummaries().single().id)
        store.restoreFromTrash(project.id)
        assertEquals(project, store.loadById(project.id))
        assertEquals(copy, store.loadById(copy.id))
        assertTrue(store.trashSummaries().isEmpty())
        assertEquals("synthetic source", source.readText())
    }

    @Test fun invalidIdsAndBlankNamesCannotModifyAnExistingProject() {
        val store = storage()
        val project = Project(name = "Keep")
        store.save(project)
        for (id in listOf("../outside", "a/b", "", "x".repeat(129))) {
            assertThrows(IllegalArgumentException::class.java) { store.save(project.copy(id = id)) }
            assertNull(store.loadById(id))
        }
        assertThrows(IllegalArgumentException::class.java) { store.rename(project.id, "   ") }
        assertEquals(project, store.loadById(project.id))
    }

    @Test fun corruptAndMismatchedProjectsAreNotLoadedById() {
        val store = storage()
        val file = store.save(Project(id = "valid", name = "Saved"))
        file.writeText("{broken")
        assertNull(store.loadById("valid"))
        assertTrue(store.summaries().isEmpty())
        val other = store.save(Project(id = "other", name = "Other"))
        file.writeText(other.readText())
        assertNull(store.loadById("valid"))
    }

    @Test fun failedReplacementCleansUpItsTemporaryFile() {
        val store = storage()
        val directory = File(temporary.root, "projects/blocked.openvideo.json").apply { mkdirs() }
        File(directory, "keep.txt").writeText("keep")
        assertThrows(Exception::class.java) { store.save(Project(id = "blocked", name = "Blocked")) }
        assertEquals(listOf(directory), File(temporary.root, "projects").listFiles()!!.toList())
        assertEquals("keep", File(directory, "keep.txt").readText())
    }

    @Test fun encodingFailureKeepsTheLastSavedVersion() {
        val store = storage()
        val original = Project(name = "Keep this version")
        store.save(original)
        val invalid = original.copy(tracks = listOf(Track(kind = TrackKind.VIDEO,
            clips = listOf(Clip(sourceUri = "content://test", sourceInMicros = 0,
                sourceOutMicros = 10, timelineStartMicros = 0, speed = Float.NaN)))))
        assertThrows(Exception::class.java) { store.save(invalid) }
        assertEquals(original, store.loadById(original.id))
        assertEquals(1, File(temporary.root, "projects").listFiles()!!.size)
    }

    @Test fun restoringNeverOverwritesAnExistingProjectWithTheSameId() {
        val store = storage()
        val original = Project(name = "In trash")
        store.save(original)
        store.moveToTrash(original.id)
        val current = original.copy(name = "Keep current")
        store.save(current)
        assertThrows(Exception::class.java) { store.restoreFromTrash(original.id) }
        assertEquals(current, store.loadById(original.id))
        assertEquals("In trash", store.trashSummaries().single().name)
    }

    @Test fun separateStorageInstancesCanSaveConcurrently() {
        val executor = Executors.newFixedThreadPool(4)
        try {
            val saves = (0 until 40).map { index -> Callable {
                storage().save(Project(id = "shared", name = "Version $index"))
            } }
            executor.invokeAll(saves, 10, TimeUnit.SECONDS).forEach { it.get() }
            assertNotNull(storage().loadById("shared"))
            assertEquals(1, File(temporary.root, "projects").listFiles()!!.size)
        } finally { executor.shutdownNow() }
    }
}

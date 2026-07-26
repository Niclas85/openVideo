package com.openvideo.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.core.engine.storage.ProjectStorage
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.Clip
import com.openvideo.core.model.Project
import com.openvideo.core.model.Track
import com.openvideo.core.model.TrackKind
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectPersistenceInstrumentedTest {

    @Test
    fun projectRoundTripAndReplacementPreserveEdits() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = ProjectStorage(context)
        val project = Project(
            id = "test-${UUID.randomUUID()}",
            name = "First",
            tracks = listOf(
                Track(
                    kind = TrackKind.VIDEO,
                    clips = listOf(
                        Clip(
                            sourceUri = "content://openvideo/test",
                            sourceInMicros = 1_000_000L,
                            sourceOutMicros = 8_000_000L,
                            timelineStartMicros = 0L,
                            effects = listOf(
                                AspectCrop(
                                    startMicros = 0L,
                                    endMicros = Long.MAX_VALUE,
                                    target = AspectRatio.RATIO_9_16,
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val savedFile = storage.save(project)

        try {
            assertEquals(project, storage.loadById(project.id))

            val renamed = project.copy(name = "Second")
            storage.save(renamed)

            val restored = storage.loadById(project.id)
            assertNotNull(restored)
            assertEquals("Second", restored?.name)
            assertTrue(
                storage.summaries().any { summary ->
                    summary.id == project.id &&
                        summary.name == "Second" &&
                        summary.modifiedAtMillis > 0L
                },
            )
            assertEquals(AspectRatio.RATIO_9_16, restored?.tracks?.first()?.clips?.first()
                ?.effects?.filterIsInstance<AspectCrop>()?.single()?.target)
        } finally {
            savedFile.delete()
        }
    }
}

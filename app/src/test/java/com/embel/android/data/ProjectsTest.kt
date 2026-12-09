package com.embel.android.data

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectsTest {
    private fun lifecycle(state: String) = Http.json.parseToJsonElement(
        """
        {"id":"0b5c7a4e-4f6d-4c1e-9d55-1c2d3e4f5a6b","owner_id":"7f1e2d3c-4b5a-4968-8776-655443322110",
         "scope":"account","title":"Harbor Coffee","current_revision":7,"created_at":"2026-12-08T10:00:00.123456+00:00",
         "deleted_at":null,"deletion_requested_at":"2026-12-08T11:00:00+00:00","deletion_state":"$state","lifecycle_version":3}
        """,
    ).jsonObject

    @Test
    fun readsTheDeletionRouteAnswer() {
        val project = ProjectLifecycle.from(lifecycle("stopping"))
        assertEquals("Harbor Coffee", project.title)
        assertEquals(7, project.currentRevision)
        assertEquals(3, project.lifecycleVersion)
        assertEquals(DeletionState.Stopping, project.deletionState)
        assertEquals(DeletionState.AwaitingResolution, ProjectLifecycle.from(lifecycle("awaiting_resolution")).deletionState)
    }

    @Test
    fun refusesAnUnknownDeletionState() {
        assertThrows(WebApiError.UnexpectedAnswer::class.java) { ProjectLifecycle.from(lifecycle("gone")) }
    }
}

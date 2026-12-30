package com.diezapp.diezapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `tests/test_resume_route.py`, más los valores que la base podría traer rotos. */
class ResumeRouteTest {
    private val stored = mutableMapOf<String, String>()
    private var clock = 1000.0
    private val resume = ResumeRoute(stored::get, stored::set) { clock }

    @Test
    fun `nothing to resume after the picker returns`() {
        resume.hold("/settings")
        resume.release()
        assertNull(resume.take())
    }

    @Test
    fun `resumes once if the app was dropped behind the picker`() {
        resume.hold("/settings")
        assertEquals("/settings", resume.take())
        assertNull(resume.take())
    }

    @Test
    fun `an old picker does not change where the app opens`() {
        resume.hold("/settings")
        clock += RESUME_MAX_AGE_SECONDS + 1
        assertNull(resume.take())
    }

    @Test
    fun `broken values are ignored`() {
        listOf("", "x", "|/settings", "NaN|/settings", "Infinity|/settings", "2000|/settings").forEach {
            stored["resume_route"] = it
            assertNull(it, resume.take())
        }
    }
}

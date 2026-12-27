package io.github.vipemee.frogtick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import io.github.vipemee.pond.R as PondR

/** What the app says, pond-kit's sentences included. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class WordsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val removed = Regex("chiffr|crypt|bout en bout|end.to.end", RegexOption.IGNORE_CASE)

    /** The owner wants none of these words (2026-12-27). */
    private fun noneRemains() {
        val ids = (R.string::class.java.fields + PondR.string::class.java.fields).filter { it.type == Int::class.java }
        assertTrue("${ids.size} strings", ids.size > 200)
        assertEquals(emptyList<String>(), ids.filter { removed.containsMatchIn(context.getString(it.getInt(null))) }.map { it.name })
    }

    /** But whoever agrees to the backup is told who could read it. */
    private fun told(words: String) = listOf(R.string.pond_sign_in_why, R.string.backup_ask_text, R.string.backup_other_text).forEach {
        assertTrue(context.getString(it), words in context.getString(it))
    }

    @Config(qualifiers = "en")
    @Test fun english() {
        noneRemains()
        told("Murena could technically read them")
        assertTrue(context.getString(R.string.tour_who_murena_text).startsWith("Yes, technically"))
        assertTrue("this app used to say that Murena could not read them" in context.getString(R.string.backup_ask_text))
    }

    @Config(qualifiers = "fr")
    @Test fun french() {
        noneRemains()
        told("Murena pourrait techniquement les lire")
        assertTrue(context.getString(R.string.tour_who_murena_text).startsWith("Oui, techniquement"))
        assertTrue("l’application disait jusqu’ici que Murena ne pouvait pas les lire" in context.getString(R.string.backup_ask_text))
    }
}

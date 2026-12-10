package com.streamtube.app

import com.streamtube.app.data.update.androidNotes
import com.streamtube.app.ui.components.NoteBlock
import com.streamtube.app.ui.components.parseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {
    private val desktopRelease = """
        ## Stream Tube 1.0.6

        This release fixes bugs on desktop and Android. It also includes **Stream Tube for Android 1.2.2**.

        ### Desktop fixes
        - **Videos with no sound**: picks another source (#461; thanks @someone).

        ### Android 1.2.2
        - **Turning the phone upright leaves fullscreen** for landscape videos (#488; thanks @someone).
        - **Age-restricted videos** say plainly that the app can't play them yet (#460).

        ### Downloads
        | File | For |
        |---|---|
        | `StreamTube-Android-1.2.2.apk` | Android 8.0 or newer |

        Thanks to everyone who reported bugs.
    """.trimIndent()

    @Test fun desktopReleaseKeepsOnlyTheAndroidSection() {
        val notes = androidNotes("v1.0.6", desktopRelease)
        assertTrue(notes.startsWith("- **Turning the phone upright"))
        assertFalse(notes.contains("Desktop"))
        assertFalse(notes.contains("Downloads"))
        assertFalse(notes.contains("Thanks to everyone"))
    }

    @Test fun androidReleaseDropsTitleAndInstallSteps() {
        val body = "## Stream Tube for Android 1.2.1\n\nDownload **x.apk** below and open it to install.\n\n### New\n- **Live chat.** Works."
        assertEquals("### New\n- **Live chat.** Works.", androidNotes("android-v1.2.1", body))
    }

    @Test fun markdownBecomesTextWithoutCredits() {
        val blocks = parseNotes(androidNotes("v1.0.6", desktopRelease))
        val first = blocks.first() as NoteBlock.Bullet
        assertEquals("Turning the phone upright leaves fullscreen for landscape videos.", first.text.text)
        assertTrue(first.text.spanStyles.isNotEmpty())
        val second = blocks[1] as NoteBlock.Bullet
        assertEquals("Age-restricted videos say plainly that the app can't play them yet.", second.text.text)
    }
}

package im.kaiye.vocalab.data.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SessionAudioStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `save exists file and delete lifecycle works`() {
        val dir = File(tempFolder.root, "session_recordings")
        val store = SessionAudioStore(dir)
        val payload = byteArrayOf(0x52, 0x49, 0x46, 0x46, 1, 2, 3, 4)

        assertFalse(store.exists("session_1"))

        store.save("session_1", payload)

        assertTrue(store.exists("session_1"))
        val savedFile = store.file("session_1")
        assertEquals("session_1.wav", savedFile.name)
        assertEquals(dir, savedFile.parentFile)
        assertArrayEquals(payload, savedFile.readBytes())

        assertTrue(store.delete("session_1"))
        assertFalse(store.exists("session_1"))
        assertFalse(store.delete("session_1"))
    }

    @Test
    fun `blank or invalid session ids are rejected safely by exists and delete`() {
        val dir = File(tempFolder.root, "session_recordings")
        val store = SessionAudioStore(dir)

        assertFalse(store.exists(""))
        assertFalse(store.exists("   "))
        assertFalse(store.exists("../escape"))
        assertFalse(store.delete(""))
        assertFalse(store.delete("a/b"))
    }

    @Test
    fun `prune deletes oldest wav files by lastModified and keeps latest count`() {
        val dir = File(tempFolder.root, "session_recordings")
        val store = SessionAudioStore(dir)
        val payload = byteArrayOf(1, 2, 3, 4)

        for (i in 1..5) {
            val id = "s$i"
            store.save(id, payload)
            assertTrue(store.file(id).setLastModified(i * 10_000L))
        }

        store.prune(keepLatest = 3)

        assertFalse(store.exists("s1"))
        assertFalse(store.exists("s2"))
        assertTrue(store.exists("s3"))
        assertTrue(store.exists("s4"))
        assertTrue(store.exists("s5"))
    }
}

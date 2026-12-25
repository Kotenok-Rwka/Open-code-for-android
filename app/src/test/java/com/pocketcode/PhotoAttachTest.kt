package com.pocketcode

import com.pocketcode.ui.PhotoAttach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoAttachTest {
    @Test
    fun fileNamesKeepOrderAndJpegExtension() {
        assertEquals("photo-1000-0.jpg", PhotoAttach.fileName(1000, 0))
        assertEquals("photo-1000-11.jpg", PhotoAttach.fileName(1000, 11))
        assertEquals(12, PhotoAttach.MAX_PHOTOS)
        assertEquals(".pocketcode/photos", PhotoAttach.REL_DIR)
    }

    @Test
    fun opencodeFlagsAddOneFilePerPhoto() {
        val flags = PhotoAttach.opencodeFlags(listOf("photo-1-0.jpg", "photo-1-1.jpg"))
        assertEquals(
            " -f '/work/.pocketcode/photos/photo-1-0.jpg' -f '/work/.pocketcode/photos/photo-1-1.jpg'",
            flags,
        )
        assertEquals("", PhotoAttach.opencodeFlags(emptyList()))
    }

    @Test
    fun agyNoteListsEveryPathAndIsEmptyWithoutPhotos() {
        assertEquals("", PhotoAttach.agyNote(emptyList()))
        val note = PhotoAttach.agyNote(listOf("a.jpg", "b.jpg"))
        assertTrue(note.contains("/work/.pocketcode/photos/a.jpg"))
        assertTrue(note.contains("/work/.pocketcode/photos/b.jpg"))
        assertTrue(note.contains("Открой"))
    }

    @Test
    fun userLabelShowsPhotoCountOnlyWhenPhotosExist() {
        assertEquals("", PhotoAttach.userLabel(0))
        assertTrue(PhotoAttach.userLabel(3).startsWith("📷 Фото: 3"))
    }

    @Test
    fun modeHintExplainsWherePhotosGo() {
        assertTrue(PhotoAttach.modeHint(antigravity = true, openCode = false).contains("проект"))
        assertTrue(PhotoAttach.modeHint(antigravity = false, openCode = true).contains("OpenCode"))
        assertTrue(PhotoAttach.modeHint(antigravity = false, openCode = false).contains("модели"))
    }
}

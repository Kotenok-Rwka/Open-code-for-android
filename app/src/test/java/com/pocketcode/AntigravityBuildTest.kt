package com.pocketcode

import com.pocketcode.ui.AntigravityBuild
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AntigravityBuildTest {
    private val log = listOf(
        "Starting a Gradle Daemon, 1 incompatible daemon could not be reused",
        "> Task :app:preBuild UP-TO-DATE",
        "> Task :app:preDebugBuild UP-TO-DATE",
        "> Task :app:mergeDebugResources",
        "> Task :app:compileDebugKotlin",
        "> Task :app:compileDebugKotlin",
        "> Task :app:compileDebugJavaWithJavac",
    ).joinToString("\n")

    @Test
    fun parsesTasksAndEstimatesProgress() {
        // Без задачи сборки APK и без подтверждённой команды — это не считаем сборкой APK.
        assertNull(AntigravityBuild.parse(log, elapsedSec = 600))
        val p = AntigravityBuild.parse(log, elapsedSec = 600, apkCommand = true)!!
        assertEquals(5, p.tasks)
        assertEquals(":app:compileDebugJavaWithJavac", p.lastTask)
        assertTrue(p.percent in 38..99)
        assertFalse(p.done || p.failed)
        assertNotNull(p.etaSec)
        val line = AntigravityBuild.line(p, 600)
        assertTrue(line.contains("сборка APK"))
        assertTrue(line.contains("≈${p.percent}%"))
        assertTrue(line.contains("осталось ≈"))
    }

    @Test
    fun percentGrowsWithStages() {
        val pre = AntigravityBuild.estimatePercent(":app:preBuild", 1)
        val compile = AntigravityBuild.estimatePercent(":app:compileDebugKotlin", 50)
        val dex = AntigravityBuild.estimatePercent(":app:compileDebugJavaWithJavac", 80) // compile stage
        val dexStage = AntigravityBuild.estimatePercent(":app:dexBuilderDebug", 90)
        val pkg = AntigravityBuild.estimatePercent(":app:packageDebug", 120)
        assertTrue(pre < compile)
        assertTrue(compile <= dex)
        assertTrue(dex < dexStage)
        assertTrue(dexStage < pkg)
        assertEquals(92, AntigravityBuild.estimatePercent(":app:whatever", 5000))
    }

    @Test
    fun doneAndFailedMarkers() {
        val ok = AntigravityBuild.parse("> Task :app:assembleDebug\nBUILD SUCCESSFUL in 12m 3s", 723)!!
        assertTrue(ok.done)
        assertFalse(ok.failed)
        assertEquals(100, ok.percent)
        assertNull(ok.etaSec)
        assertTrue(AntigravityBuild.line(ok, 723).contains("готово"))

        val bad = AntigravityBuild.parse(
            "> Task :app:compileDebugKotlin\ne: file.kt:10:5 Unresolved reference: Foo\nFAILURE: Build failed with an exception.\nBUILD FAILED in 2m",
            120,
            apkCommand = true,
        )!!
        assertTrue(bad.failed)
        assertFalse(bad.done)
        assertTrue(bad.error.contains("Unresolved reference"))
        assertTrue(AntigravityBuild.line(bad, 120).contains("ошибка"))
    }

    @Test
    fun ignoresNonBuildOutput() {
        assertNull(AntigravityBuild.parse("hello\nworld"))
        assertFalse(AntigravityBuild.looksLikeBuild("ok"))
        assertTrue(AntigravityBuild.looksLikeBuild(log))
    }

    @Test
    fun testRunIsNotApkBuild() {
        val tests = listOf(
            "> Task :app:preBuild UP-TO-DATE",
            "> Task :app:compileDebugKotlin",
            "> Task :app:testDebugUnitTest",
            "> Task :app:testDebugUnitTest",
            "BUILD SUCCESSFUL in 1m",
        ).joinToString("\n")
        assertNull(AntigravityBuild.parse(tests))
        // Даже если в моменте подумали, что идёт сборка, задача тестов останавливает счётчик.
        assertNull(AntigravityBuild.parse(tests, apkCommand = true))
        // Явный запуск тестов не считается сборкой даже без задач тестов в логе.
        assertNull(AntigravityBuild.parse(log, apkCommand = true, testCommand = true))
        // Обычная команда Gradle без задачи APK (например, tasks) — не сборка.
        assertNull(AntigravityBuild.parse("> Task :app:tasks\nBUILD SUCCESSFUL in 2s"))
    }

    @Test
    fun findsNewestTaskLogOfConversation() {
        val home = File.createTempFile("agy-home", "").apply { delete(); mkdirs() }
        try {
            val dir = File(home, ".gemini/antigravity-cli/brain/c-1/.system_generated/tasks").apply { mkdirs() }
            val old = File(dir, "task-1.log").apply { writeText("> Task :app:preBuild\nBUILD SUCCESSFUL in 1s") }
            old.setLastModified(1_000L)
            val fresh = File(dir, "task-2.log").apply { writeText("> Task :app:compileDebugKotlin\n> Task :app:assembleDebug\n") }
            fresh.setLastModified(System.currentTimeMillis())

            assertEquals(fresh, AntigravityBuild.newestTaskLog(home, "c-1", 500L))
            val p = AntigravityBuild.readProgress(home, "c-1", 500L, 100)!!
            assertEquals(":app:assembleDebug", p.lastTask)
            assertTrue(AntigravityBuild.buildFresh(home, "c-1", 500L, System.currentTimeMillis()))
            // Без id берётся самая свежая беседа.
            assertEquals(fresh, AntigravityBuild.newestTaskLog(home, null, 500L))
            // Небезопасный id не даёт выйти из папки brain.
            val brain = File(home, ".gemini/antigravity-cli/brain").canonicalPath
            assertTrue(AntigravityBuild.tasksDir(home, "../../etc").canonicalPath.startsWith(brain))
            assertEquals("", AntigravityBuild.tail(File(dir, "missing.log")))

            val big = File(dir, "task-3.log").apply { writeText("x".repeat(500) + "\n> Task :app:dexBuilderDebug\n") }
            assertTrue(AntigravityBuild.tail(big, 60).contains("> Task"))
        } finally {
            home.deleteRecursively()
        }
    }
}

package com.pocketcode

import com.pocketcode.ui.OpenCodeInstall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeInstallTest {
    private val cmd = OpenCodeInstall.command()

    /** Знак доллара в проверяемых строках скрипта. */
    private val d = "\$"

    @Test
    fun downloadsPlatformTarballDirectlyFromRegistry() {
        assertTrue(cmd.contains("curl -fL --connect-timeout 20 --max-time 300"))
        assertTrue(cmd.contains("${d}B/${d}P/-/${d}P-${d}V.tgz"))
        assertTrue(cmd.contains("https://registry.npmjs.org"))
        assertTrue(cmd.contains("https://registry.npmmirror.com"))
        assertTrue(cmd.contains("package/bin/opencode"))
        // npm и node для установки больше не нужны: в proot npm падал с ENOTEMPTY
        assertFalse(cmd.contains("npm install"))
        assertFalse(cmd.contains("apk add --no-cache curl ca-certificates libgcc libstdc++ gcompat git nodejs npm"))
    }

    @Test
    fun choosesBuildByLibcNotByPackageManager() {
        assertTrue(cmd.contains("/etc/alpine-release"))
        assertTrue(cmd.contains("ldd --version 2>&1 | grep -qi musl"))
        assertTrue(cmd.contains("P=\"opencode-linux-${d}A-musl\""))
        assertTrue(cmd.contains("P=\"opencode-linux-${d}A\""))
        // musl-бинарник в Ubuntu не запускается («not found»), glibc в Alpine тоже
        assertTrue(cmd.contains("LIBC=musl"))
        assertTrue(cmd.contains("LIBC=glibc"))
    }

    @Test
    fun x64WithoutAvx2GetsBaselineBuild() {
        // на эмуляторах и старых x64-процессорах обычная сборка падает по SIGILL
        assertTrue(cmd.contains("grep -qw avx2 /proc/cpuinfo"))
        assertTrue(cmd.contains("P=\"${d}P-baseline\""))
        // baseline-пакетов для musl нет (404), поэтому там остаётся обычная сборка
        assertTrue(cmd.contains("if [ \"${d}MUSL\" = 1 ]; then\n    echo \"   AVX2 нет"))
    }

    @Test
    fun installsOnlyOpencodeOne() {
        // npm latest и GitHub latest сейчас отдают OpenCode 2, а приложение работает с 1.x
        assertTrue(cmd.contains("case \"${d}V\" in 1.*)"))
        assertTrue(cmd.contains("case \"${d}OLD\" in\n    1.*)"))
        assertTrue(cmd.contains("v1\\.[0-9][0-9.]*"))
        assertTrue(cmd.contains("releases/download/v${d}GV/${d}P.tar.gz"))
        // у свежего v1-релиза может ещё не быть файла: проверяем его и откатываемся на проверенную версию
        assertTrue(cmd.contains("curl -sIL --max-time 20"))
        assertTrue(cmd.contains(OpenCodeInstall.FALLBACK_VERSION))
    }

    @Test
    fun ubuntuInstallsDebPackagesWithoutHangingApt() {
        assertTrue(cmd.contains("command -v apt-get"))
        assertTrue(cmd.contains("libstdc++6 libgcc-s1"))
        assertTrue(cmd.contains("--no-install-recommends"))
        assertTrue(cmd.contains("apt-get ${d}APT update"))
        // таймауты и IPv4: иначе apt в proot висит без вывода
        assertTrue(cmd.contains("Acquire::http::Timeout=20"))
        assertTrue(cmd.contains("Acquire::https::Timeout=20"))
        assertTrue(cmd.contains("Acquire::ForceIPv4=true"))
        assertTrue(cmd.contains("Dpkg::Use-Pty=0"))
        // недоделанная прошлая установка dpkg блокирует apt
        assertTrue(cmd.contains("dpkg --configure -a"))
    }

    @Test
    fun alpineInstallsMuslLibraries() {
        // проверено на настоящем Alpine: musl-бинарнику нужны только libstdc++ и libgcc
        for (pkg in listOf("curl", "ca-certificates", "libstdc++", "libgcc")) {
            assertTrue(pkg, cmd.contains(pkg))
        }
        assertTrue(cmd.contains("apk add --no-cache ${d}PKGS"))
    }

    @Test
    fun downloadResumesAndHasTimeouts() {
        assertTrue(cmd.contains("--max-time 300"))
        assertTrue(cmd.contains("--speed-limit 2048 --speed-time 60"))
        assertTrue(cmd.contains("-C -"))
        assertTrue(cmd.contains("продолжаю с места обрыва"))
        // видно, что загрузка идёт, а не тишина
        assertTrue(cmd.contains("скачано ${d}MB МБ"))
    }

    @Test
    fun checksDownloadIntegrity() {
        assertTrue(cmd.contains("sha1sum"))
        assertTrue(cmd.contains("gzip -t"))
        assertTrue(cmd.contains("контрольная сумма не совпала"))
    }

    @Test
    fun installsAtomicallyWithoutSecondCopy() {
        // достаём сразу в .opencode.new и переименовываем: старый бинарник не остаётся полузаписанным
        assertTrue(cmd.contains("tar -xzf \"${d}1\" -O package/bin/opencode > \"${d}LINK/.opencode.new\""))
        assertTrue(cmd.contains("mv -f \"${d}LINK/.opencode.new\" \"${d}LINK/opencode\""))
        assertTrue(cmd.contains("chmod 755 \"${d}LINK/.opencode.new\""))
        assertTrue(cmd.contains("TMO=\"timeout 120\""))
        assertTrue(cmd.contains("${d}TMO \"${d}LINK/opencode\" --version"))
    }

    @Test
    fun checksFreeSpace() {
        assertTrue(cmd.contains("df -Pk"))
        assertTrue(cmd.contains(OpenCodeInstall.MIN_FREE_KB.toString()))
        assertTrue(cmd.contains("мало места"))
    }

    @Test
    fun doesNothingWhenWorkingVersionAlreadyInstalled() {
        assertTrue(cmd.contains("уже установлен OpenCode ${d}OLD, ничего не меняю"))
        // проверка идёт до скачивания и до apt
        assertTrue(cmd.indexOf("уже установлен OpenCode") < cmd.indexOf("скачиваю OpenCode"))
    }

    @Test
    fun reportsResultForFreeStart() {
        // «Начать бесплатно» ищет именно эту строку и код выхода 0
        assertTrue(cmd.contains("код установки: 0"))
        assertTrue(cmd.contains("код установки: 1"))
        assertTrue(cmd.trimEnd().endsWith("exit 1"))
    }

    @Test
    fun linkDirIsConfigurable() {
        val c = OpenCodeInstall.command("/opt/bin")
        assertTrue(c.contains("LINK='/opt/bin'"))
        assertTrue(c.contains("${d}LINK/opencode"))
        assertFalse(c.contains("@LINK@"))
        assertFalse(c.contains("§"))
    }

    @Test
    fun shellBlocksAreBalanced() {
        assertEquals(Regex("\\bif\\b").findAll(cmd).count(), Regex("\\bfi\\b").findAll(cmd).count())
        // циклы закрываются одним done: и for, и while
        val loops = Regex("\\b(for|while)\\b").findAll(cmd).count()
        assertEquals(loops, Regex("\\bdone\\b").findAll(cmd).count())
    }

    @Test
    fun scriptSyntaxIsValid() {
        val p = try { ProcessBuilder("sh", "-n", "-c", OpenCodeInstall.command()).redirectErrorStream(true).start() } catch (e: Exception) { return }
        assertEquals(p.inputStream.bufferedReader().readText(), 0, p.waitFor())
    }
}

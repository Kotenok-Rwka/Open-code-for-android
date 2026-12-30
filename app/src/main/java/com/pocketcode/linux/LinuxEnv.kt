package com.pocketcode.linux

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import com.pocketcode.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

/**
 * Linux внутри приложения: Alpine rootfs + proot (лежит в jniLibs как libproot.so,
 * так как Android разрешает запускать только файлы из папки нативных библиотек).
 * Rootfs скачивается при установке, а не вшит в APK.
 */
private const val PCROOT = """#!/bin/sh
# pcroot: выполнить команду на Android (вне Linux) через приложение PocketCode. Пользователь подтверждает каждый раз.
D=/tmp/pcbridge
mkdir -p "§D"
if [ "§1" = "--wait" ]; then
  ID="§2"
else
  if [ -z "§1" ]; then echo "usage: pcroot 'команда' | pcroot --wait ID"; exit 2; fi
  ID="§(date +%s)-§§-§(od -An -N2 -tu2 /dev/urandom | tr -d ' ')"
  printf '%s' "§1" > "§D/§ID.tmp" && mv "§D/§ID.tmp" "§D/§ID.req"
fi
i=0
while [ ! -f "§D/§ID.out" ] && [ §i -lt 330 ]; do sleep 0.3 2>/dev/null || sleep 1; i=§((i+1)); done
if [ -f "§D/§ID.out" ]; then
  cat "§D/§ID.out"
  rc=§(cat "§D/§ID.rc" 2>/dev/null)
  rm -f "§D/§ID".*
  exit §{rc:-0}
fi
echo "PENDING §ID: пользователь ещё не ответил в приложении PocketCode. Подожди и вызови: pcroot --wait §ID"
exit 3
"""

private const val APK_COMPAT = """#!/bin/sh
# PocketCode: apk-совместимость для Ubuntu. Старые скрипты приложения зовут apk, а apt не понимает его флаги.
map() {
  case "§1" in
    py3-pip) echo python3-pip ;;
    build-base|make|gcc|g++) echo build-essential ;;
    android-tools) echo adb ;;
    font-dejavu) echo fonts-dejavu-core ;;
    openjdk17) echo openjdk-17-jdk-headless ;;
    gcompat) echo libc6 ;;
    libstdc++) echo libstdc++6 ;;
    *) echo "§1" ;;
  esac
}
CMD="§1"
shift 2>/dev/null
case "§CMD" in
  add)
    PKGS=""
    SKIP=""
    for a in "§@"; do
      case "§a" in
        --no-cache|--update-cache|-q|--quiet) ;;
        --virtual) SKIP=1 ;;
        *) if [ -n "§SKIP" ]; then SKIP=""; else PKGS="§PKGS §(map "§a")"; fi ;;
      esac
    done
    [ -z "§PKGS" ] && exit 0
    apt-get -o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 update -qq >/dev/null 2>&1
    DEBIAN_FRONTEND=noninteractive apt-get -o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 install -y -qq --fix-missing §PKGS
    ;;
  info)
    for a in "§@"; do
      case "§a" in -e|--exists) ;; *) dpkg -s "§(map "§a")" >/dev/null 2>&1 || exit 1 ;; esac
    done
    ;;
  search)
    exit 1
    ;;
  del|remove)
    for a in "§@"; do
      case "§a" in -q) ;; *) apt-get remove -y -qq "§(map "§a")" >/dev/null 2>&1 ;; esac
    done
    ;;
  update)
    apt-get -o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 update -qq
    ;;
  *)
    echo "apk (совместимость Ubuntu): команда §CMD не поддерживается" >&2
    exit 127
    ;;
esac
"""

private const val AGENTS_MD = """# PocketCode: как выйти на сам Android

Ты работаешь внутри Linux-песочницы (proot) в приложении PocketCode на телефоне. Это НЕ Android: здесь нет /system, dumpsys, su, а uid=0 фиктивный. Напрямую системные данные телефона отсюда не прочитать.

Чтобы выполнить команду на самом телефоне (как `adb shell`: `dumpsys audio`, `getprop`, `logcat -d`, `settings get`, `pm list packages`), используй:

    pcroot 'команда'

Команда уходит в приложение. Пользователь видит её в окне подтверждения и сам решает, выполнять ли её. Выполняется от root (Magisk su), а если root нет — через Shizuku (shell или root). Вывод вернётся как обычный вывод команды.

Правила:
1. Сначала только диагностика и чтение. Одна команда за раз, коротко объясни пользователю, зачем она.
2. Ответ `PENDING <id>` значит, что пользователь ещё решает (ему нужно время). Подожди и вызови `pcroot --wait <id>`. Не отправляй ту же команду заново.
3. Ответ, начинающийся с `Отказано`, значит запрет: не обходи его, предложи другой путь.
4. Команды, которые меняют систему (settings put, setprop, pm disable, rm, kill), сначала опиши в чате: что сделает и чем рискует. Выполняй только после согласия пользователя.
5. Для работы с файлами проекта (/work) root не нужен.
6. Для других Android-устройств по Wi-Fi в Linux есть обычный `adb` (команда есть, если пользователь поставил его в «Устройствах»). Для этого же телефона без root используй `pcroot`: он работает через Shizuku.
"""

class LinuxEnv(private val context: Context) {
    private val base = File(context.filesDir, "linux")
    val rootfs = File(base, "rootfs")
    private val marker = File(base, "installed")
    private val nativeDir = File(context.applicationInfo.nativeLibraryDir)

    /** true — запускать proot без seccomp (нужно на некоторых прошивках). */
    @Volatile
    var noSeccomp = false

    /** true — без --link2symlink (на части телефонов эта опция ломает запуск). */
    @Volatile
    var noLink = false

    /** Какой образ установлен/выбран: ALPINE или UBUNTU. */
    @Volatile
    var flavor: String = RootFsChoice.ALPINE.name

    private val prootBin get() = File(nativeDir, "libproot.so")

    fun isSupported(): Boolean = prootBin.exists() && alpineArch() != null
    // /bin/sh в Alpine — абсолютный симлинк, с хоста он «не существует», поэтому проверяем busybox;
    // в Ubuntu проверяем типичный для ubuntu-base путь.
    fun isInstalled(): Boolean {
        if (!marker.exists()) return false
        val stored = runCatching { marker.readText().trim() }.getOrDefault("ok")
        // Старые установки помечались «ok» — это всегда Alpine.
        val installed = if (stored == "ok") RootFsChoice.ALPINE.name else stored
        if (installed != flavor) return false
        return when (flavor) {
            RootFsChoice.UBUNTU.name -> File(rootfs, "bin/bash").exists() || File(rootfs, "usr/bin/bash").exists() || File(rootfs, "bin/busybox").exists()
            else -> File(rootfs, "bin/busybox").exists()
        }
    }

    companion object {
        /** Установка/удаление делят одну папку rootfs: вкладки должны ждать друг друга. */
        private val INSTALL_LOCK = Mutex()

        /** Имя вшитого в APK архива Alpine для архитектуры [arch] (aarch64 или armv7). */
        fun bundledAssetName(arch: String): String = "linux/alpine-$arch.tar.gz"
    }

    private fun alpineArch(): String? = Build.SUPPORTED_ABIS.firstNotNullOfOrNull {
        when (it) {
            "arm64-v8a" -> "aarch64"
            "armeabi-v7a" -> "armv7"
            else -> null
        }
    }

    private fun urls(arch: String): List<String> =
        listOf("3.20.3", "3.20.2", "3.19.4").map {
            "https://dl-cdn.alpinelinux.org/alpine/v${it.substringBeforeLast('.')}/releases/$arch/alpine-minirootfs-$it-$arch.tar.gz"
        }

    /** Команда запуска sh -c внутри Linux. Папка проекта видна как /work. */
    fun processBuilder(command: String, projectRoot: File, cwd: File): ProcessBuilder {
        val root = projectRoot.canonicalFile
        val rel = runCatching { cwd.canonicalFile.relativeTo(root).path }.getOrDefault("")
        val guestCwd = if (rel.isEmpty() || rel.startsWith("..")) "/work" else "/work/$rel"
        File(rootfs, "tmp").mkdirs()
        File(rootfs, "root").mkdirs()
        refreshDns()
        // Скачанные GGUF лежат в приватной папке приложения (models). Подключаем её в Linux,
        // иначе llama-server не видит модель и не может её запустить.
        val models = File(context.filesDir, "models").apply { mkdirs() }
        File(rootfs, "root/.pocketcode/models").mkdirs()
        val args = mutableListOf(
            prootBin.absolutePath,
            "--kill-on-exit", *(if (noLink) emptyArray() else arrayOf("--link2symlink")), "-0",
            "-r", rootfs.absolutePath,
            "-b", "/dev", "-b", "/proc",
            "-b", "${root.absolutePath}:/work",
            "-b", "${models.absolutePath}:/root/.pocketcode/models",
            "-w", guestCwd,
            "/bin/sh", "-c", command,
        )
        val pb = ProcessBuilder(args).redirectErrorStream(true)
        pb.environment().apply {
            clear()
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            put("HOME", "/root")
            put("TERM", "dumb")
            put("LANG", "C.UTF-8")
            put("TMPDIR", "/tmp")
            put("PROOT_TMP_DIR", File(base, "ptmp").apply { mkdirs() }.absolutePath)
            put("PROOT_LOADER", File(nativeDir, "libproot-loader.so").absolutePath)
            File(nativeDir, "libproot-loader32.so").takeIf { it.exists() }?.let { put("PROOT_LOADER_32", it.absolutePath) }
            if (noSeccomp) put("PROOT_NO_SECCOMP", "1")
        }
        return pb
    }

    /**
     * Записывает /etc/resolv.conf rootfs: DNS активной сети телефона + запасные публичные.
     * Вызывается перед каждым запуском proot: при включённом VPN публичные 8.8.8.8/1.1.1.1
     * часто недоступны напрямую, а DNS из LinkProperties идёт через туннель. Без этого apt
     * и запросы к нейросетям внутри Linux висят или падают «сервер недоступен».
     */
    fun refreshDns() {
        val servers = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.getLinkProperties(cm.activeNetwork)?.dnsServers
                ?.mapNotNull { it?.hostAddress }
                .orEmpty()
        }.getOrDefault(emptyList())
        File(rootfs, "etc").mkdirs()
        File(rootfs, "etc/resolv.conf").writeText(LinuxDns.resolvConf(servers))
    }

    /** Скачивает и распаковывает rootfs, затем проверяет, что proot вообще работает. */
    suspend fun install(onProgress: (String) -> Unit): String = withContext(Dispatchers.IO) {
        // Установка из двух вкладок одновременно не должна перемешивать файлы.
        INSTALL_LOCK.withLock {
        val arch = alpineArch() ?: error("Эта архитектура процессора не поддерживается")
        require(prootBin.exists()) { "В приложении нет proot для этого телефона" }
        val ubuntu = flavor == RootFsChoice.UBUNTU.name
        val distro = if (ubuntu) "Ubuntu" else "Alpine Linux"
        // Старый rootfs не трогаем до успешной распаковки: неудачное скачивание его не стирает.
        base.mkdirs()

        val archive = File(base, "rootfs.tar.gz")
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .build()
        var lastError: String? = null
        var ok = false
        // Alpine вшит в APK: интернет для установки не нужен. Ubuntu скачивается с официального зеркала.
        val bundled = if (ubuntu) null else runCatching { context.assets.open(bundledAssetName(arch)) }.getOrNull()
        if (bundled != null) {
            onProgress("Беру Alpine Linux из приложения…")
            try {
                bundled.use { input -> FileOutputStream(archive).use { out -> input.copyTo(out) } }
                ok = archive.length() > 0
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        val imageUrls = if (ubuntu) {
            val a = when (arch) { "aarch64" -> "arm64"; "armv7" -> "armhf"; else -> arch }
            RootFsCatalog.ubuntuUrls(a)
        } else urls(arch)
        for (url in imageUrls) {
            if (ok) break
            onProgress("Скачиваю $distro…")
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}: $url"
                        return@use
                    }
                    val body = resp.body ?: return@use
                    val total = body.contentLength()
                    var done = 0L
                    var lastShown = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(archive).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (done - lastShown > 1024 * 1024) {
                                    lastShown = done
                                    onProgress("Скачиваю $distro: ${formatSize(done)}" + if (total > 0) " из ${formatSize(total)}" else "")
                                }
                            }
                        }
                    }
                    ok = true
                }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
            if (ok) break
        }
        if (!ok) error("Не удалось скачать $distro: $lastError")

        onProgress("Распаковываю…")
        val staging = File(base, "rootfs.staging")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            extract(archive, staging)
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
        archive.delete()

        // Меняем rootfs только после успешной распаковки; старый держим, пока proot не проверен.
        val backup = File(base, "rootfs.old")
        backup.deleteRecursively()
        val hadOld = rootfs.exists()
        if (hadOld && !rootfs.renameTo(backup)) {
            staging.deleteRecursively()
            error("Не удалось заменить Linux: старая папка rootfs занята")
        }
        if (!staging.renameTo(rootfs)) {
            if (hadOld) backup.renameTo(rootfs)
            staging.deleteRecursively()
            error("Не удалось заменить Linux: новая папка не переименовалась")
        }
        val oldMarker = marker.takeIf { it.isFile }?.readText()
        marker.delete()
        try {
            if (ubuntu) installApkCompat()
            refreshDns()
            File(rootfs, "tmp").mkdirs()
            File(rootfs, "root").mkdirs()

            onProgress("Проверяю запуск…")
            val tries = listOf(false to false, true to false, true to true, false to true)
            val log = StringBuilder()
            var worked = false
            for ((ns, nl) in tries) {
                noSeccomp = ns; noLink = nl
                val o = probe()
                if (o.contains("pocketcode-ok")) { worked = true; break }
                log.append("— без seccomp=$ns, без link2symlink=$nl:\n").append(o.take(700)).append("\n")
            }
            if (!worked) {
                error("proot не запустился на этом телефоне (проверено 4 режима):\n" + log.toString().take(2800))
            }
            marker.writeText(flavor)
        } catch (t: Throwable) {
            // Неудачная установка возвращает рабочий старый Linux, а не оставляет телефон без него.
            noSeccomp = false; noLink = false
            rootfs.deleteRecursively()
            if (hadOld) backup.renameTo(rootfs)
            oldMarker?.let { marker.writeText(it) }
            throw t
        }
        backup.deleteRecursively()
        "Готово ($distro)" + (if (noSeccomp) " (без seccomp)" else "") + (if (noLink) " (без link2symlink)" else "")
        }
    }

    private fun probe(): String {
        val pb = processBuilder("echo pocketcode-ok; cat /etc/os-release", base, base)
        return try {
            val p = pb.start()
            p.outputStream.close()
            val text = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(60, TimeUnit.SECONDS)) p.destroyForcibly()
            text
        } catch (e: Exception) {
            "Ошибка запуска: ${e.message}"
        }
    }

    /**
     * Мост Linux → Android: команда `pcroot` кладёт запрос в /tmp/pcbridge, приложение показывает окно подтверждения
     * и возвращает вывод команды, выполненной на телефоне (su). Инструкция для OpenCode пишется только при включённом мосте.
     */
    fun configureBridge(enabled: Boolean, extra: String = "") {
        if (!isInstalled()) return
        val bin = File(rootfs, "usr/local/bin").apply { mkdirs() }
        val script = File(bin, "pcroot")
        script.writeText(PCROOT.replace('§', '$'))
        script.setReadable(true, false); script.setWritable(true, true); script.setExecutable(true, false)
        File(rootfs, "tmp/pcbridge").mkdirs()
        // Один и тот же текст читают OpenCode (AGENTS.md) и Antigravity CLI (GEMINI.md / AGENTS.md).
        val text = (if (enabled) AGENTS_MD else "") + (if (extra.isNotBlank()) "\n" + extra else "")
        val targets = listOf(
            "root/.config/opencode/AGENTS.md",
            "root/.gemini/GEMINI.md",
            "root/.gemini/antigravity-cli/AGENTS.md",
        )
        for (rel in targets) {
            val md = File(rootfs, rel)
            if (text.isBlank()) md.delete() else {
                md.parentFile?.mkdirs()
                md.writeText(text)
            }
        }
    }

    /** Прописывает автора коммитов и токен GitHub для настоящего git внутри Linux. */
    fun configureGit(name: String, email: String, token: String) {
        if (!isInstalled()) return
        val root = File(rootfs, "root").apply { mkdirs() }
        File(root, ".gitconfig").writeText(
            "[user]\n\tname = ${name.ifBlank { "PocketCode" }}\n\temail = ${email.ifBlank { "pocketcode@users.noreply.github.com" }}\n" +
                "[safe]\n\tdirectory = *\n[credential]\n\thelper = store\n[init]\n\tdefaultBranch = main\n",
        )
        val cred = File(root, ".git-credentials")
        if (token.isBlank()) cred.delete()
        else cred.writeText("https://x-access-token:$token@github.com\n")
    }

    /** false — сейчас идёт установка из другой вкладки, удалять нельзя. */
    fun uninstall(): Boolean {
        if (!INSTALL_LOCK.tryLock()) return false
        try {
            marker.delete()
            rootfs.deleteRecursively()
            File(base, "rootfs.staging").deleteRecursively()
            File(base, "rootfs.old").deleteRecursively()
            return true
        } finally {
            INSTALL_LOCK.unlock()
        }
    }

    /**
     * Совместимость со старыми инструкциями приложения: встроенные скрипты (OpenCode, Android SDK,
     * ffmpeg) зовут apk. В Ubuntu кладём крошечный apk→apt переходник, чтобы они продолжали работать,
     * а агент при этом получает apt в промпте и подсказках.
     */
    private fun installApkCompat() {
        val bin = File(rootfs, "usr/local/bin").apply { mkdirs() }
        val shim = File(bin, "apk")
        shim.writeText(APK_COMPAT.replace('§', '$'))
        shim.setReadable(true, false)
        shim.setWritable(true, true)
        shim.setExecutable(true, false)
    }

    private fun extract(archive: File, dest: File) {
        val destCanon = dest.canonicalPath
        TarArchiveInputStream(GzipCompressorInputStream(archive.inputStream().buffered())).use { tar ->
            while (true) {
                val e = tar.nextTarEntry ?: break
                val name = e.name.removePrefix("./").trimEnd('/')
                if (name.isEmpty()) continue
                val target = File(dest, name)
                val canon = target.canonicalFile.parentFile?.canonicalPath ?: continue
                if (canon != destCanon && !canon.startsWith(destCanon + File.separator)) continue
                when {
                    e.isDirectory -> {
                        target.mkdirs()
                        target.setReadable(true, true); target.setWritable(true, true); target.setExecutable(true, true)
                    }
                    e.isSymbolicLink -> {
                        target.parentFile?.mkdirs()
                        Files.deleteIfExists(target.toPath())
                        Files.createSymbolicLink(target.toPath(), Paths.get(e.linkName))
                    }
                    e.isLink -> {
                        val src = File(dest, e.linkName.removePrefix("./"))
                        if (src.isFile) {
                            target.parentFile?.mkdirs()
                            src.copyTo(target, overwrite = true)
                        }
                    }
                    e.isFile -> {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out -> tar.copyTo(out) }
                        target.setReadable(true, true)
                        target.setWritable(true, true)
                        if (e.mode and 0b001_001_001 != 0) target.setExecutable(true, true)
                    }
                }
            }
        }
    }
}

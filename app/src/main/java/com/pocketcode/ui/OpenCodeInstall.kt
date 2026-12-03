package com.pocketcode.ui

/**
 * Установка официального OpenCode 1.x внутри Linux (встроенный Alpine и Ubuntu) одной командой.
 * Одна и та же команда для чата и терминала.
 *
 * Почему так:
 * - OpenCode 1 ставится готовым бинарником из пакета opencode-linux-<arch>[-baseline][-musl].
 *   npm/node для установки больше не нужны: раньше `npm install -g` в proot падал с ENOTEMPTY
 *   и оставлял нерабочий бинарник.
 * - Сборка выбирается по libc: Alpine — musl, Ubuntu/Debian — glibc (musl-бинарник в glibc не запускается).
 *   Для x64 без AVX2 (эмуляторы, старые CPU) берётся baseline-сборка, иначе процесс падает по SIGILL.
 * - Берётся только OpenCode 1.x: npm `latest` и GitHub могут отдать OpenCode 2, а приложение
 *   работает с командами и сессиями первой версии.
 *
 * Шаги: архитектура и libc → свободное место → проверка прошлой установки → системные пакеты
 * (apt с таймаутами и без рекомендаций, либо apk) → загрузка с докачкой, проверкой sha1 и gzip
 * → атомарная замена бинарника → проверка `opencode --version`.
 *
 * В конце печатается «код установки: 0» или «код установки: 1» (по этой строке работает
 * «Начать бесплатно»). Если OpenCode 1.x уже работает, установка ничего не трогает.
 */
object OpenCodeInstall {
    /** Папка из PATH внутри Linux, куда кладётся opencode. */
    const val LINK_DIR = "/usr/local/bin"

    /** Версия на случай, если реестр и GitHub не отдали номер последней 1.x. */
    const val FALLBACK_VERSION = "1.19.6"

    /**
     * Минимум свободного места в КБ. Архив ≈76 МБ, распакованный бинарник ≈206 МБ;
     * извлекаем сразу на место, поэтому пик ≈283 МБ и остаётся запас на журналы и apt.
     */
    const val MIN_FREE_KB = 400000

    // В тексте скрипта вместо знака доллара стоит «§», чтобы не экранировать его в каждой строке.
    private val SCRIPT = """
echo "=== OpenCode: установка ==="
LINK='@LINK@'
PIN='@FALLBACK@'
MINFREE=@MINFREE@
TMP="/tmp/oc-install.§§"

say() { echo ""; echo ">> §*"; }
fail() { echo ""; echo "ОШИБКА: §*"; echo "код установки: 1"; exit 1; }
free_kb() { df -Pk "§1" 2>/dev/null | awk 'NR==2{print §4}'; }
TMO="timeout 120"
command -v timeout >/dev/null 2>&1 || TMO=""

say "1/6 система"
ARCH=§(uname -m)
case "§ARCH" in
  aarch64|arm64) A=arm64 ;;
  x86_64|amd64) A=x64 ;;
  *) fail "процессор §ARCH не поддерживается: для OpenCode нужны arm64 или x64." ;;
esac
MUSL=0
[ -f /etc/alpine-release ] && MUSL=1
if command -v ldd >/dev/null 2>&1 && ldd --version 2>&1 | grep -qi musl; then MUSL=1; fi
if [ "§MUSL" = 1 ]; then
  P="opencode-linux-§A-musl"
  LIBC=musl
  PKGS="curl ca-certificates tar gzip libstdc++ libgcc"
else
  P="opencode-linux-§A"
  LIBC=glibc
  PKGS="curl ca-certificates tar gzip libstdc++6 libgcc-s1"
fi
if [ "§A" = x64 ] && ! grep -qw avx2 /proc/cpuinfo 2>/dev/null; then
  # baseline-сборки есть только для glibc: musl-baseline не выпускается, иначе был бы 404
  if [ "§MUSL" = 1 ]; then
    echo "   AVX2 нет, а musl-сборки без AVX2 нет: пробую обычную musl"
  else
    P="§P-baseline"
  fi
fi
echo "   §ARCH, libc §LIBC, сборка §P"

say "2/6 место на диске"
for D in /tmp "§(dirname "§LINK")"; do
  F=§(free_kb "§D")
  if [ -n "§F" ] && [ "§F" -lt "§MINFREE" ] 2>/dev/null; then
    fail "мало места в §D: свободно §((F / 1024)) МБ, нужно §((MINFREE / 1024)) МБ. Освободи память телефона и повтори."
  fi
done

say "3/6 проверяю прошлую установку"
mkdir -p "§LINK" 2>/dev/null || true
# Проверяем записью, а не [ -w ]: в proot с поддельным root access() врёт и говорит «нельзя»
if ! ( : > "§LINK/.oc-write" ) 2>/dev/null; then fail "нет прав писать в §LINK"; fi
rm -f "§LINK/.oc-write"
# -f, а не -x: в proot с поддельным root access() врёт и считает файл неисполняемым
if [ -f "§LINK/opencode" ]; then
  OLD=§(§TMO "§LINK/opencode" --version 2>/dev/null | head -n 1)
  case "§OLD" in
    1.*) echo "   уже установлен OpenCode §OLD, ничего не меняю"; echo "код установки: 0"; exit 0 ;;
    "") echo "   установленный OpenCode не запускается, ставлю заново" ;;
    *) echo "   стоит §OLD, а приложению нужен OpenCode 1: ставлю свежий 1.x" ;;
  esac
fi
# старый бинарник убираем до распаковки: иначе старый и новый занимают место одновременно
rm -f "§LINK/opencode" "§LINK/.opencode.new"
rm -rf "§TMP" /tmp/oc-dl /tmp/package /tmp/opencode.tgz /tmp/oc-install.*.log 2>/dev/null
mkdir -p "§TMP"
R=§(npm root -g 2>/dev/null)
[ -n "§R" ] || R=/usr/local/lib/node_modules
rm -rf "§R"/opencode-ai "§R"/opencode-linux-* 2>/dev/null

say "4/6 системные пакеты"
if command -v apt-get >/dev/null 2>&1; then
  export DEBIAN_FRONTEND=noninteractive
  # Sandbox::User=root: в proot apt не может переключиться на пользователя _apt («Could not switch saved set-user-ID»)
  APT="-o APT::Sandbox::User=root -o Acquire::Retries=3 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 -o Acquire::ForceIPv4=true -o Dpkg::Use-Pty=0 -o Acquire::Languages=none"
  # недоделанная прошлая установка dpkg держит apt и он «висит» без вывода
  dpkg --configure -a >/dev/null 2>&1 || true
  echo "   ставлю: §PKGS"
  apt-get §APT update -qq >"§TMP-apt.log" 2>&1 || echo "   индекс пакетов не обновился, ставлю из имеющегося"
  apt-get §APT install -y --no-install-recommends §PKGS >>"§TMP-apt.log" 2>&1 || {
    echo "   apt не смог поставить всё:"
    tail -n 6 "§TMP-apt.log" 2>/dev/null | sed 's/^/   /'
  }
elif command -v apk >/dev/null 2>&1; then
  echo "   ставлю: §PKGS"
  apk add --no-cache §PKGS >"§TMP-apk.log" 2>&1 || {
    echo "   apk не смог поставить всё:"
    tail -n 6 "§TMP-apk.log" 2>/dev/null | sed 's/^/   /'
  }
fi
for X in curl tar gzip sha1sum; do
  command -v "§X" >/dev/null 2>&1 || fail "в системе нет команды §X. Ubuntu: apt-get update && apt-get install -y curl tar gzip coreutils. Alpine: apk add curl tar gzip coreutils."
done

# скачать URL в файл, продолжая с места обрыва; 0 — получилось
fetch() {
  rm -f "§2"
  N=0
  while [ "§N" -lt 3 ]; do
    N=§((N + 1))
    curl -fL --connect-timeout 20 --max-time 300 --speed-limit 2048 --speed-time 60 \
      -C - "§1" -o "§2" >/dev/null 2>&1 &
    CP=§!
    LAST=0
    while kill -0 "§CP" 2>/dev/null; do
      sleep 5
      SZ=§(wc -c < "§2" 2>/dev/null || echo 0)
      MB=§((SZ / 1048576))
      if [ "§MB" -ge §((LAST + 10)) ]; then echo "   скачано §MB МБ"; LAST=§MB; fi
    done
    wait "§CP"
    RC=§?
    [ "§RC" = 0 ] && return 0
    if [ "§RC" = 33 ] || [ "§RC" = 22 ]; then rm -f "§2"; fi
    echo "   загрузка прервалась (попытка §N из 3), продолжаю с места обрыва"
  done
  return 1
}

# архив целый и (если известна) совпадает контрольная сумма
ok_archive() {
  [ -s "§1" ] || return 1
  if [ -n "§2" ] && [ "§(sha1sum "§1" 2>/dev/null | cut -d' ' -f1)" != "§2" ]; then
    echo "   контрольная сумма не совпала"; return 1
  fi
  if ! gzip -t "§1" 2>/dev/null; then echo "   архив повреждён"; return 1; fi
  return 0
}

# достать бинарник из архива и атомарно заменить старый
install_tar() {
  rm -f "§LINK/.opencode.new"
  tar -xzf "§1" -O package/bin/opencode > "§LINK/.opencode.new" 2>/dev/null || tar -xzf "§1" -O opencode > "§LINK/.opencode.new" 2>/dev/null
  if [ ! -s "§LINK/.opencode.new" ]; then
    rm -f "§LINK/.opencode.new"
    echo "   в архиве нет бинарника"
    return 1
  fi
  chmod 755 "§LINK/.opencode.new" 2>/dev/null || true
  mv -f "§LINK/.opencode.new" "§LINK/opencode" 2>/dev/null || return 1
  return 0
}

verify() {
  V=§(§TMO "§LINK/opencode" --version 2>&1 | head -n 1)
  case "§V" in
    1.*) echo "   запускается: §V"; return 0 ;;
  esac
  echo "   не запускается: §V"
  ldd "§LINK/opencode" 2>&1 | grep -i "not found" | head -n 4 | sed 's/^/   /'
  return 1
}

say "5/6 скачиваю OpenCode"
DONE=0
for B in https://registry.npmjs.org https://registry.npmmirror.com; do
  echo "   источник §B"
  J=§(curl -fsSL --retry 2 --retry-delay 2 --connect-timeout 15 --max-time 60 "§B/§P/latest" 2>/dev/null)
  V=§(echo "§J" | grep -o '"version"[: ]*"[^"]*"' | head -n 1 | cut -d'"' -f4)
  S=§(echo "§J" | grep -o '"shasum"[: ]*"[0-9a-f]*"' | head -n 1 | cut -d'"' -f4)
  case "§V" in 1.*) ;; *) V="" ;; esac
  if [ -z "§V" ]; then
    # latest уже OpenCode 2 — берём проверенную версию и её контрольную сумму
    V="§PIN"
    S=§(curl -fsSL --connect-timeout 15 --max-time 60 "§B/§P/§V" 2>/dev/null | grep -o '"shasum"[: ]*"[0-9a-f]*"' | head -n 1 | cut -d'"' -f4)
  fi
  echo "   версия §V"
  if fetch "§B/§P/-/§P-§V.tgz" "§TMP/oc.tgz"; then
    if ok_archive "§TMP/oc.tgz" "§S"; then
      if install_tar "§TMP/oc.tgz" && verify; then DONE=1; break; fi
    fi
  fi
  rm -f "§TMP/oc.tgz"
done
if [ "§DONE" != 1 ]; then
  echo "   запасной источник: GitHub (только OpenCode 1.x)"
  GV=§(curl -fsSL --max-time 30 "https://api.github.com/repos/anomalyco/opencode/releases?per_page=100" 2>/dev/null | grep -o '"tag_name"[: ]*"v1\.[0-9][0-9.]*"' | head -n 1 | sed 's/.*"v\([0-9.]*\)".*/\1/')
  [ -n "§GV" ] || GV="§PIN"
  URL="https://github.com/anomalyco/opencode/releases/download/v§GV/§P.tar.gz"
  H=§(curl -sIL --max-time 20 -o /dev/null -w '%{http_code}' "§URL" 2>/dev/null)
  if [ "§H" != 200 ] && [ "§GV" != "§PIN" ]; then
    GV="§PIN"
    URL="https://github.com/anomalyco/opencode/releases/download/v§GV/§P.tar.gz"
  fi
  echo "   §URL"
  if fetch "§URL" "§TMP/gh.tgz" && ok_archive "§TMP/gh.tgz" "" && install_tar "§TMP/gh.tgz" && verify; then DONE=1; fi
fi

rm -rf "§TMP"
if [ "§DONE" = 1 ]; then
  say "6/6 готово"
  echo "OpenCode установлен: §LINK/opencode"
  echo "Проверка: opencode --version"
  echo "код установки: 0"
  exit 0
fi
say "6/6 не удалось"
echo "--- диагностика ---"
uname -a
[ -f /etc/os-release ] && head -n 2 /etc/os-release
df -h /usr/local /tmp 2>&1 | tail -n 3
ls -l "§LINK/opencode" 2>&1
"§LINK/opencode" --version 2>&1 | head -n 5
echo "Что делать: проверь интернет/VPN и свободное место, затем повтори установку."
echo "код установки: 1"
exit 1
""".trimIndent()

    fun command(linkDir: String = LINK_DIR): String =
        SCRIPT
            .replace("@LINK@", linkDir)
            .replace("@FALLBACK@", FALLBACK_VERSION)
            .replace("@MINFREE@", MIN_FREE_KB.toString())
            .replace('§', '$')
}

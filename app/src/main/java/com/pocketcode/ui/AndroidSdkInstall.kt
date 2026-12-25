package com.pocketcode.ui

/**
 * Команда установки всего, что нужно для сборки Android-приложений в Linux приложения (Alpine + proot):
 * JDK 17, командные инструменты Android SDK, платформа и build-tools. Ставится в [SDK_DIR], не в проект.
 *
 * Важное ограничение: Gradle для сборки APK вызывает aapt2, а Google выпускает его только для x86_64 (glibc).
 * На телефоне с процессором ARM он не запустится. Поэтому скрипт ищет рабочий aapt2 (из SDK, из пакетов Alpine,
 * либо положенный вручную в [AAPT2_DIR]), проверяет его запуском и только тогда прописывает его в
 * ~/.gradle/gradle.properties. Если рабочего aapt2 нет, скрипт честно об этом пишет и советует облачную сборку.
 */
object AndroidSdkInstall {
    /** Где лежит SDK внутри Linux. */
    const val SDK_DIR = "/opt/android-sdk"

    /** Сюда можно положить свой aapt2 для этого процессора: скрипт его подхватит. */
    const val AAPT2_DIR = "/opt/android-sdk/aapt2-native"

    const val CMDLINE_TOOLS_URL = "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

    /** Минимум свободного места в КБ: JDK, инструменты, платформа и кэш Gradle. */
    const val MIN_FREE_KB = 1500000

    /** Минимум свободной оперативки в МБ: Gradle без неё уходит в OOM. Меньше — сразу облачная сборка. */
    const val MIN_RAM_MB = 2000

    const val PLATFORM = "platforms;android-34"
    const val BUILD_TOOLS = "build-tools;34.0.0"

    /** Строка для начала команд агента: после неё sdkmanager и Gradle находят SDK. */
    const val ENV_PREFIX = "export ANDROID_HOME=$SDK_DIR ANDROID_SDK_ROOT=$SDK_DIR; "

    // В тексте скрипта вместо знака доллара стоит «§», чтобы не экранировать его в каждой строке.
    private val SCRIPT = """
echo "Установка Android SDK и JDK"
FREE=§(df -Pk /usr/local 2>/dev/null | awk 'NR==2{print §4}')
if [ -n "§FREE" ] && [ "§FREE" -lt @MINFREE@ ] 2>/dev/null; then
  echo "Мало места: свободно около §((FREE / 1024)) МБ, нужно не меньше §((@MINFREE@ / 1024)) МБ. Освободи память телефона и повтори."
  echo "код установки SDK: 1"
  exit 1
fi
AV=§(awk '/MemAvailable/ {print int(§2/1024)}' /proc/meminfo 2>/dev/null)
if [ -n "§AV" ] && [ "§AV" -gt 0 ] && [ "§AV" -lt @MINRAM@ ] 2>/dev/null; then
  echo "Свободной оперативки около §AV МБ, для сборки нужно хотя бы @MINRAM@ МБ. На этом телефоне сборка, скорее всего, не пройдёт: Gradle упрётся в память."
  echo "Лучше собирать в облаке: попроси агента добавить GitHub Actions (android.yml) — он соберёт APK и даст ссылку."
  echo "код установки SDK: 2"
  exit 2
fi
M=''
for p in openjdk17 bash unzip curl ca-certificates git; do apk info -e §p >/dev/null 2>&1 || M="§M §p"; done
if [ -n "§M" ]; then
  echo "Ставлю:§M"
  apk add --no-cache §M 2>&1 | tail -n 3
  for p in §M; do apk info -e §p >/dev/null 2>&1 || apk add --no-cache §p 2>&1 | tail -n 2; done
fi
JH=/usr/lib/jvm/default-jvm
[ -x "§JH/bin/java" ] || JH=§(ls -d /usr/lib/jvm/java-17-openjdk* 2>/dev/null | head -n 1)
if [ -z "§JH" ] || ! "§JH/bin/java" -version >/dev/null 2>&1; then
  echo "Java не установилась. Проверь интернет (при блокировках включи VPN) и повтори."
  echo "код установки SDK: 1"
  exit 1
fi
mkdir -p /usr/local/bin
for t in java javac jar keytool; do [ -x "§JH/bin/§t" ] && ln -sf "§JH/bin/§t" /usr/local/bin/§t; done
export JAVA_HOME=§JH
SDK=@SDK@
export ANDROID_HOME=§SDK ANDROID_SDK_ROOT=§SDK
mkdir -p §SDK/cmdline-tools
if [ ! -x §SDK/cmdline-tools/latest/bin/sdkmanager ]; then
  echo "Скачиваю командные инструменты Android SDK"
  rm -rf /tmp/clt
  GOT=0
  # архив, целиком скачанный в прошлый раз, не качаем заново; недокачанный продолжаем с места обрыва
  [ -f /tmp/clt.zip ] && unzip -tq /tmp/clt.zip >/dev/null 2>&1 && GOT=1
  [ "§GOT" = 1 ] || for N in 1 2 3 4 5 6; do
    if curl -fL --connect-timeout 20 --max-time 300 --speed-limit 1024 --speed-time 45 -C - "@URL@" -o /tmp/clt.zip; then GOT=1; break; fi
    echo "Загрузка оборвалась (попытка §N из 6), качаю дальше с места обрыва"
    sleep 3
  done
  if [ "§GOT" != 1 ]; then echo "Не скачалось с dl.google.com за 6 попыток. Проверь интернет (при блокировках включи VPN) и повтори."; echo "код установки SDK: 1"; exit 1; fi
  unzip -q /tmp/clt.zip -d /tmp/clt || { rm -f /tmp/clt.zip; echo "Архив повреждён, повтори."; echo "код установки SDK: 1"; exit 1; }
  mkdir -p §SDK/cmdline-tools/latest
  cp -r /tmp/clt/cmdline-tools/. §SDK/cmdline-tools/latest/
  rm -rf /tmp/clt /tmp/clt.zip
fi
SM=§SDK/cmdline-tools/latest/bin/sdkmanager
echo "Принимаю лицензии"
yes | §SM --sdk_root=§SDK --licenses >/dev/null 2>&1
echo "Ставлю платформу и build-tools"
for N in 1 2 3; do
  §SM --sdk_root=§SDK "@PLATFORM@" "@BUILDTOOLS@" 2>&1 | tail -n 4
  [ -d §SDK/platforms ] && [ -n "§(ls §SDK/platforms 2>/dev/null)" ] && break
  echo "Платформа не скачалась (попытка §N из 3), пробую ещё раз"
  sleep 3
done
if [ ! -d §SDK/platforms ] || [ -z "§(ls §SDK/platforms 2>/dev/null)" ]; then
  echo "Платформа Android не установилась. Проверь интернет и повтори."
  echo "код установки SDK: 1"
  exit 1
fi
A2=''
for C in @AAPT2DIR@/aapt2 §SDK/build-tools/*/aapt2 §(command -v aapt2 2>/dev/null); do
  [ -x "§C" ] && "§C" version >/dev/null 2>&1 && { A2="§C"; break; }
done
if [ -z "§A2" ]; then
  apk search -e aapt2 2>/dev/null | grep -q . && apk add --no-cache aapt2 2>&1 | tail -n 2
  C=§(command -v aapt2 2>/dev/null)
  [ -n "§C" ] && "§C" version >/dev/null 2>&1 && A2="§C"
fi
mkdir -p ~/.gradle
grep -v -e '^android.aapt2FromMavenOverride=' -e '^org.gradle.java.home=' -e '^org.gradle.daemon=' -e '^org.gradle.workers.max=' -e '^org.gradle.jvmargs=' ~/.gradle/gradle.properties 2>/dev/null > ~/.gradle/gradle.properties.new
echo "org.gradle.java.home=§JH" >> ~/.gradle/gradle.properties.new
[ -n "§A2" ] && echo "android.aapt2FromMavenOverride=§A2" >> ~/.gradle/gradle.properties.new
# Ограничения для телефона: без фоновых демонов, не больше 2 сборщиков и 1,5 ГБ памяти — иначе Gradle съедает RAM и греет телефон.
echo "org.gradle.daemon=false" >> ~/.gradle/gradle.properties.new
echo "org.gradle.workers.max=2" >> ~/.gradle/gradle.properties.new
echo "org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m" >> ~/.gradle/gradle.properties.new
mv -f ~/.gradle/gradle.properties.new ~/.gradle/gradle.properties
if [ -f settings.gradle ] || [ -f settings.gradle.kts ]; then
  grep -q '^sdk.dir=' local.properties 2>/dev/null || echo "sdk.dir=§SDK" >> local.properties
  echo "В проект добавлен local.properties с путём к SDK"
fi
echo "Java: §(java -version 2>&1 | head -n 1)"
echo "SDK: §SDK, платформы: §(ls §SDK/platforms | tr '\n' ' ')"
if [ -n "§A2" ]; then
  echo "aapt2: работает (§A2). Сборка Gradle на телефоне возможна."
else
  echo "aapt2: НЕ запускается на этом процессоре (§(uname -m)). Gradle не сможет собрать APK на телефоне."
  echo "Что можно: положить свой рабочий aapt2 в @AAPT2DIR@ и повторить, либо собирать в облаке через GitHub Actions."
fi
echo "Перед командами сборки: @ENV@"
echo "код установки SDK: 0"
""".trimIndent()

    /**
     * Ограничения Gradle для телефона в ~/.gradle/gradle.properties: без фоновых демонов,
     * не больше двух сборщиков и 1,5 ГБ памяти. Повторный запуск безопасен: старые строки
     * заменяются, остальные настройки файла остаются.
     */
    fun limitsCommand(): String = LIMITS_SCRIPT.replace('§', '$')

    private val LIMITS_SCRIPT = """
mkdir -p /root/.gradle
P=/root/.gradle/gradle.properties
grep -v -e '^org.gradle.daemon=' -e '^org.gradle.workers.max=' -e '^org.gradle.jvmargs=' "§P" 2>/dev/null > "§P.new"
printf '%s\n' 'org.gradle.daemon=false' 'org.gradle.workers.max=2' 'org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m' >> "§P.new"
if [ ! -f "§P" ] || ! cmp -s "§P" "§P.new" 2>/dev/null; then mv -f "§P.new" "§P"; fi
rm -f "§P.new" 2>/dev/null
echo ok
""".trimIndent()

    fun command(): String =
        SCRIPT
            .replace("@SDK@", SDK_DIR)
            .replace("@URL@", CMDLINE_TOOLS_URL)
            .replace("@PLATFORM@", PLATFORM)
            .replace("@BUILDTOOLS@", BUILD_TOOLS)
            .replace("@AAPT2DIR@", AAPT2_DIR)
            .replace("@MINFREE@", MIN_FREE_KB.toString())
            .replace("@MINRAM@", MIN_RAM_MB.toString())
            .replace("@ENV@", ENV_PREFIX.trim())
            .replace('§', '$')
}

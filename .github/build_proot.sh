#!/bin/bash
# Сборка proot для Android из termux/proot. Ветка proot-me/green-green-avk (0.15) не умеет
# переводить execveat, а Android 17 (патч 2026-11+) вызывает execve через execveat — на нём
# старый proot падает с «execve("/usr/bin/sh"): No such file or directory».
set -e
shopt -s nullglob

ANDROID_HOME=${ANDROID_HOME:-/usr/local/lib/android/sdk}
NDK=${ANDROID_NDK:-$ANDROID_HOME/ndk/28.2.13676358}
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-$(uname -m)"
# Тот же коммит termux/proot, из которого собраны библиотеки в app/src/main/jniLibs
PROOT_COMMIT=${PROOT_COMMIT:-38186ea7fbdd3b2dafdac8c60d441b4933694109}
TALLOC_V=2.4.3
API=24

mkdir -p b out/arm64-v8a out/armeabi-v7a
cd b

if [ ! -d proot/src ]; then
  curl -fsSL "https://github.com/termux/proot/archive/$PROOT_COMMIT.tar.gz" | tar -xz
  mv "proot-$PROOT_COMMIT" proot
fi
if [ ! -d "talloc-$TALLOC_V" ]; then
  curl -fsSL "https://download.samba.org/pub/talloc/talloc-$TALLOC_V.tar.gz" | tar -xz
fi

# Минимальный config.h talloc под bionic (Android NDK): все нужные функции libc есть.
cat > "talloc-$TALLOC_V/config.h" <<'EOF'
#define HAVE_STDINT_H 1
#define HAVE_STDBOOL_H 1
#define HAVE_BOOL 1
#define HAVE_INTPTR_T 1
#define HAVE_UINTPTR_T 1
#define HAVE_PTRDIFF_T 1
#define HAVE_UNISTD_H 1
#define HAVE_STRING_H 1
#define HAVE_STRINGS_H 1
#define HAVE_SYS_TYPES_H 1
#define HAVE_SYS_PARAM_H 1
#define HAVE_LIMITS_H 1
#define HAVE_INTTYPES_H 1
#define HAVE_DLFCN_H 1
#define HAVE_STDLIB_H 1
#define HAVE_STDIO_H 1
#define HAVE_ERRNO_H 1
#define HAVE_FCNTL_H 1
#define HAVE_SYS_STAT_H 1
#define HAVE_SYS_TIME_H 1
#define HAVE_SYS_WAIT_H 1
#define HAVE_CTYPE_H 1
#define HAVE_SIGNAL_H 1
#define HAVE_SYS_MMAN_H 1
#define HAVE_SYS_UIO_H 1
#define HAVE_TIME_H 1
#define HAVE_VASPRINTF 1
#define HAVE_C99_VSNPRINTF 1
#define HAVE_ASPRINTF 1
#define HAVE_SNPRINTF 1
#define HAVE_VSNPRINTF 1
#define HAVE_VDPRINTF 1
#define HAVE_STRNDUP 1
#define HAVE_STRNLEN 1
#define HAVE_STRERROR 1
#define HAVE_ERRNO_DECL 1
#define HAVE_STRDUP 1
#define HAVE_MEMMOVE 1
#define HAVE_MEMALIGN 1
#define HAVE_MKTIME 1
#define HAVE_TIMEGM 1
#define HAVE_UTIME 1
#define HAVE_UTIMES 1
#define HAVE_DECL_ENVIRON 1
#define HAVE_SETENV 1
#define HAVE_SETENV_DECL 1
#define HAVE_UNSETENV 1
#define HAVE_SETEUID 1
#define HAVE_SETEGID 1
#define HAVE_CHOWN 1
#define HAVE_CHROOT 1
#define HAVE_LINK 1
#define HAVE_READLINK 1
#define HAVE_SYMLINK 1
#define HAVE_REALPATH 1
#define HAVE_LCHOWN 1
#define HAVE_SETLINEBUF 1
#define HAVE_STRCASESTR 1
#define HAVE_STRSEP 1
#define HAVE_STRTOK_R 1
#define HAVE_STRTOLL 1
#define HAVE_STRTOULL 1
#define HAVE_FTRUNCATE 1
#define HAVE_INITGROUPS 1
#define HAVE_DLERROR 1
#define HAVE_DLOPEN 1
#define HAVE_DLSYM 1
#define HAVE_DLCLOSE 1
#define HAVE_SOCKETPAIR 1
#define HAVE_CONNECT 1
#define HAVE_GETHOSTBYNAME 1
#define HAVE_GETIFADDRS 1
#define HAVE_FREEIFADDRS 1
#define HAVE_GET_CURRENT_DIR_NAME 1
#define HAVE_CLOCK_GETTIME 1
#define HAVE_STRERROR_R 1
#define STRERROR_XSI_NOT_GNU 1
#define STRERROR_R_XSI_NOT_GNU 1
#define HAVE_PREAD 1
#define HAVE_PWRITE 1
#define HAVE_MKDTEMP 1
#define HAVE_SECURE_MKSTEMP 1
#define HAVE_DUP2 1
#define HAVE_MREMAP 1
#define HAVE_SHARED_MMAP 1
#define HAVE_INCOHERENT_MMAP 1
#define HAVE_SYS_AUXV_H 1
#define HAVE_GETAUXVAL 1
#define HAVE_CONSTRUCTOR_ATTRIBUTE 1
#define HAVE_VA_COPY 1
#define HAVE_FUNCTION_MACRO 1
#define HAVE_func_MACRO 1
#define HAVE_USLEEP 1
#define TALLOC_BUILD_VERSION_MAJOR 2
#define TALLOC_BUILD_VERSION_MINOR 4
#define TALLOC_BUILD_VERSION_RELEASE 3
EOF

# Патчи исходника proot (в рабочей копии b/proot):
# — выравнивание сегментов 16 КБ (Android 15+ на страницах 16 КБ);
# — loader-info.awk без gawk-функции strtonum (на Ubuntu awk = mawk).
python3 - <<'PY'
import re
p = 'proot/src/GNUmakefile'
s = open(p).read()
s = s.replace(
    'LDFLAGS  += -ltalloc -Wl,-z,noexecstack',
    'LDFLAGS  += -L$(TALLOC_LIB) -ltalloc -Wl,-z,noexecstack -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384')
old = 'LOADER_LDFLAGS$1 += -static -nostdlib -Wl$(BUILD_ID_NONE),-Ttext=$(LOADER_ADDRESS$1)$(ROSEGMENT),-z,noexecstack'
new = old + ',-z,max-page-size=16384,-z,common-page-size=16384'
if old in s:
    s = s.replace(old, new)
open(p, 'w').write(s)

p = 'proot/src/loader/loader-info.awk'
s = open(p).read()
if 'function hex' not in s:
    fn = 'function hex(s,  n,i,c){ s=tolower(s); sub(/^0x/,"",s); n=0; for(i=1;i<=length(s);i++){c=index("0123456789abcdef",substr(s,i,1))-1; n=n*16+c} return n }\n'
    s = fn + s
s = s.replace('strtonum("0x" $2)', 'hex($2)')
open(p, 'w').write(s)
PY

for ARCH in arm64 arm32; do
  if [ "$ARCH" = arm64 ]; then
    CC=$TOOLCHAIN/bin/aarch64-linux-android$API-clang
    TARGETS="proot loader/loader loader/loader-m32"
  else
    CC=$TOOLCHAIN/bin/armv7a-linux-androideabi$API-clang
    TARGETS="proot loader/loader"
  fi
  LINKER=$CC
  TALLOC_LIB="$PWD/talloc-$ARCH/lib"
  mkdir -p "$TALLOC_LIB"
  "$CC" -O2 -D__STDC_WANT_LIB_EXT1__=1 -D_GNU_SOURCE -D_FILE_OFFSET_BITS=64 \
    -I"talloc-$TALLOC_V" -I"talloc-$TALLOC_V/lib/replace" \
    -c "talloc-$TALLOC_V/talloc.c" -o "talloc-$ARCH/talloc.o"
  "$TOOLCHAIN/bin/llvm-ar" rcs "$TALLOC_LIB/libtalloc.a" "talloc-$ARCH/talloc.o"

  TOP="$PWD"
  (
    cd proot/src
    make distclean >/dev/null 2>&1 || true
    export CC LINKER TALLOC_LIB
    export LD="$LINKER" AR="$TOOLCHAIN/bin/llvm-ar" STRIP="$TOOLCHAIN/bin/llvm-strip"
    export OBJCOPY="$TOOLCHAIN/bin/llvm-objcopy" OBJDUMP="$TOOLCHAIN/bin/llvm-objdump"
    export CFLAGS="-O2 -I$TOP/talloc-$TALLOC_V -Wno-implicit-function-declaration"
    export CPPFLAGS='-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -DARG_MAX=131072 -DVERSION=\"5.1.107.107-termux\"'
    export PROOT_UNBUNDLE_LOADER=/usr/local/libexec/proot
    make V=0 -j4 $TARGETS
    "$STRIP" --strip-unneeded proot
    "$STRIP" loader/loader
    if [ -f loader/loader-m32 ]; then "$STRIP" loader/loader-m32; fi
    if [ "$ARCH" = arm64 ]; then
      cp proot ../../../out/arm64-v8a/libproot.so
      cp loader/loader ../../../out/arm64-v8a/libproot-loader.so
      cp loader/loader-m32 ../../../out/arm64-v8a/libproot-loader32.so
    else
      cp proot ../../../out/armeabi-v7a/libproot.so
      cp loader/loader ../../../out/armeabi-v7a/libproot-loader.so
    fi
  )
done

ls -la ../out/*
(strings ../out/arm64-v8a/libproot.so | grep -i execveat | head -3) || true

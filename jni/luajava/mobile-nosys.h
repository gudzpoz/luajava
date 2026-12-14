#ifndef MOBILE_NOSYS_H
#define MOBILE_NOSYS_H

/* Workaround before LuaJIT supports RISC-V */
#if (defined(__riscv) || defined(__riscv__)) && __riscv_xlen == 64
#define LJ_TARGET_RISCV64 1
#define LJ_64 1
#if defined(__linux__)
#define LJ_TARGET_LINUX 1
#define LJ_TARGET_DLOPEN 1
#endif
#else
/* Borrowing arch info from LuaJIT */
#include "lj/lj_arch.h"
#endif

/* Disabling exception usage */
#define LUA_USE_LONGJMP

/* For #include "lua.h/luaconf.h" in amalgam builds. */
#define LUA_CORE
#define luaall_c

/* Export symbols on Windows */
#if LJ_TARGET_WINDOWS && defined(LUA_CUSTOM_AMALG_H)
#define LUA_BUILD_AS_DLL
#endif

/* EmmyLua compatibility: do not inline hooked function calls */
#if defined(__GNUC__) && !defined(__clang__)
#define EMMYLUA_HOOK_ENTRY __attribute__((noinline, noclone))
#elif defined(__clang__)
#define EMMYLUA_HOOK_ENTRY __attribute__((noinline))
#elif defined(_MSC_VER)
#define EMMYLUA_HOOK_ENTRY __declspec(noinline)
#else
#define EMMYLUA_HOOK_ENTRY
#endif

/* Disabling "system" calls for iOS builds */
#if LJ_NO_SYSTEM
#include <stdlib.h>

#define system(cmd) (((cmd) == NULL) ? 0 : -1)
#endif

/* Using versioned Glibc symbols on Linux */
#if LJ_TARGET_LINUX && defined(__GLIBC__) && !defined(LUAJIT_NO_LOG2) && !defined(LJ_NO_SYSTEM)

/*
 * The following symbols are extracted with the shell command:
 * nm --dynamic --with-symbol-versions lua5?/libs/linux* / *.so \
 * | grep GLIBC | grep --invert-match <common versions>
 *
 * To update the list in case of glibc updates, run scripts/glibc-compat.sh.
 *
 * This does not work for LuaJIT, which uses an independent build routine.
 */

#if LJ_TARGET_ARM64
__asm__(".symver exp,exp@GLIBC_2.17");
__asm__(".symver log,log@GLIBC_2.17");
__asm__(".symver log2,log2@GLIBC_2.17");
__asm__(".symver pow,pow@GLIBC_2.17");
__asm__(".symver fmod,fmod@GLIBC_2.17");
#elif LJ_TARGET_ARM
__asm__(".symver exp,exp@GLIBC_2.4");
__asm__(".symver log,log@GLIBC_2.4");
__asm__(".symver log2,log2@GLIBC_2.4");
__asm__(".symver pow,pow@GLIBC_2.4");
__asm__(".symver fmod,fmod@GLIBC_2.4");
#elif LJ_64
__asm__(".symver exp,exp@GLIBC_2.2.5");
__asm__(".symver log,log@GLIBC_2.2.5");
__asm__(".symver log2,log2@GLIBC_2.2.5");
__asm__(".symver pow,pow@GLIBC_2.2.5");
__asm__(".symver fmod,fmod@GLIBC_2.2.5");
#elif LJ_32
__asm__(".symver exp,exp@GLIBC_2.0");
__asm__(".symver log,log@GLIBC_2.0");
__asm__(".symver log2,log2@GLIBC_2.1");
__asm__(".symver pow,pow@GLIBC_2.0");
__asm__(".symver fmod,fmod@GLIBC_2.0");
#endif
#if LJ_TARGET_ARM64
__asm__(".symver dlclose,dlclose@GLIBC_2.17");
__asm__(".symver dlerror,dlerror@GLIBC_2.17");
__asm__(".symver dlopen,dlopen@GLIBC_2.17");
__asm__(".symver dlsym,dlsym@GLIBC_2.17");
__asm__(".symver __isoc23_fscanf,fscanf@GLIBC_2.17");
__asm__(".symver __isoc23_strtoul,strtoul@GLIBC_2.17");
__asm__(".symver __isoc23_strtoull,strtoull@GLIBC_2.17");
#elif LJ_TARGET_ARM
__asm__(".symver dlclose,dlclose@GLIBC_2.4");
__asm__(".symver dlerror,dlerror@GLIBC_2.4");
__asm__(".symver dlopen,dlopen@GLIBC_2.4");
__asm__(".symver dlsym,dlsym@GLIBC_2.4");
__asm__(".symver __isoc23_fscanf,fscanf@GLIBC_2.4");
__asm__(".symver __isoc23_strtoul,strtoul@GLIBC_2.4");
__asm__(".symver __isoc23_strtoull,strtoull@GLIBC_2.4");
#elif LJ_64
__asm__(".symver dlclose,dlclose@GLIBC_2.2.5");
__asm__(".symver dlerror,dlerror@GLIBC_2.2.5");
__asm__(".symver dlopen,dlopen@GLIBC_2.2.5");
__asm__(".symver dlsym,dlsym@GLIBC_2.2.5");
__asm__(".symver __isoc23_fscanf,fscanf@GLIBC_2.2.5");
__asm__(".symver __isoc23_strtoul,strtoul@GLIBC_2.2.5");
__asm__(".symver __isoc23_strtoull,strtoull@GLIBC_2.2.5");
#elif LJ_32
__asm__(".symver dlclose,dlclose@GLIBC_2.0");
__asm__(".symver dlerror,dlerror@GLIBC_2.0");
__asm__(".symver dlopen,dlopen@GLIBC_2.1");
__asm__(".symver dlsym,dlsym@GLIBC_2.0");
__asm__(".symver __isoc23_fscanf,fscanf@GLIBC_2.0");
__asm__(".symver __isoc23_strtoul,strtoul@GLIBC_2.0");
__asm__(".symver __isoc23_strtoull,strtoull@GLIBC_2.0");
#endif

#endif

#endif /* !MOBILE_NOSYS_H */

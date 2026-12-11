#ifndef LUA_CUSTOM_AMALG_H
#define LUA_CUSTOM_AMALG_H

#include "mobile-nosys.h"

extern "C" {

/*
* all.c -- Lua core, libraries and interpreter in a single file
*/

#define LUA_CORE
#define LUA_LIB
#define lvm_c

#include "lua.h"
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_pcallk) (lua_State *L, int nargs, int nresults, int errfunc,
                  lua_KContext ctx, lua_KFunction k);
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_resume) (lua_State *L, lua_State *from, int narg);

#include "lapi.c"
#include "lcode.c"
#include "lctype.c"
#include "ldebug.c"
#include "ldo.c"
#include "ldump.c"
#include "lfunc.c"
#include "lgc.c"
#include "llex.c"
#include "lmem.c"
#include "lobject.c"
#include "lopcodes.c"
#include "lparser.c"
#include "lstate.c"
#include "lstring.c"
#include "ltable.c"
#include "ltm.c"
#include "lundump.c"
#include "lvm.c"
#include "lzio.c"

#include "lauxlib.c"
#include "lbaselib.c"
#include "lbitlib.c"
#include "lcorolib.c"
#include "ldblib.c"
#include "liolib.c"
#include "linit.c"
#include "lmathlib.c"
#include "loadlib.c"
#include "loslib.c"
#include "lstrlib.c"
#include "ltablib.c"
#include "lutf8lib.c"

}

#endif /* !LUA_CUSTOM_AMALG_H */

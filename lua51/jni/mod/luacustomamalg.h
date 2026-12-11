#ifndef LUA_CUSTOM_AMALG_H
#define LUA_CUSTOM_AMALG_H

#include "mobile-nosys.h"

extern "C" {

#include "lua.h"
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_pcall) (lua_State *L, int nargs, int nresults, int errfunc);
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_resume) (lua_State *L, int narg);

#include "all-lib.c"

}

#endif /* !LUA_CUSTOM_AMALG_H */

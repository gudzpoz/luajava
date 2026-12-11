#ifndef LUA_CUSTOM_AMALG_H
#define LUA_CUSTOM_AMALG_H

#include "mobile-nosys.h"

extern "C" {

#define MAKE_LIB

#include "lua.h"
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_pcallk) (lua_State *L, int nargs, int nresults, int errfunc,
                  lua_KContext ctx, lua_KFunction k);
LUA_API EMMYLUA_HOOK_ENTRY
int (lua_resume) (lua_State *L, lua_State *from, int narg,
                  int *nres);

#include "onelua.c"

}

#endif /* !LUA_CUSTOM_AMALG_H */

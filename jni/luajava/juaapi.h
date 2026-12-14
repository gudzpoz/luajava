#ifndef JUAAPI_H
#define JUAAPI_H

#include "lua.hpp"
#include "jni.h"

#include "jua.h"

/**
 * Expects the obj is a global ref
 */
template <const char *R>
static int pushJ(JNIEnv * env, lua_State * L, jobject obj) {
  if (obj == NULL) {
    lua_pushnil(L);
    return 1;
  }
  JavaUdata * data = (JavaUdata *) lua_newuserdata(L, sizeof(JavaUdata));
  data->tag = R;
  data->ref = NULL;
  luaL_setmetatable(L, R);

  jobject global = env->NewGlobalRef(obj);
  if (global == NULL) {
    lua_pop(L, 1);
    lua_pushnil(L);
    return 1;
  }
  data->ref = global;
  return 1;
}

#define HANDLE_EXCEPTION(env) \
    jthrowable e = env->ExceptionOccurred(); \
    if (e != NULL)

int jclassIndex(lua_State * L);
int jclassNewIndex(lua_State * L);
int jclassCall(lua_State * L);
int jclassSigCall(lua_State * L);
int jobjectIndex(lua_State * L);
int jobjectSigCall(lua_State * L);
int jobjectNewIndex(lua_State * L);
int jobjectEquals(lua_State * L);
int jarrayLength(lua_State * L);
int jarrayIndex(lua_State * L);
int jarrayNewIndex(lua_State * L);
int jfunctionWrapper(lua_State * L);
int jmoduleLoad(lua_State * L);
int jloadModule(lua_State * L);

int jpackageImport(lua_State * L);

#endif /* JUAAPI_H! */

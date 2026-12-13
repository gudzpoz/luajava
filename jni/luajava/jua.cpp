#include "jni.h"
#include "lua.hpp"

#include "jua.h"
#include "juaapi.h"

#include <limits.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "mobile-nosys.h"
#if LJ_TARGET_DLOPEN
#include <dlfcn.h>
int reopenAsGlobal(const char * file) {
  return dlopen(file, RTLD_LAZY | RTLD_GLOBAL) == NULL ? -1 : 0;
}
#else
int reopenAsGlobal(const char * file) {
  return 0;
}
#endif

// For template usage
const char JAVA_CLASS_META_REGISTRY[] = "__jclass__";
const char JAVA_OBJECT_META_REGISTRY[] = "__jobject__";
const char JAVA_ARRAY_META_REGISTRY[] =  "__jarray__";
const char JAVA_PACKAGE_META_REGISTRY[] =  "__jpackage__";

// Bindings
// party.iroiro.jua.JuaAPI
jclass    juaapi_class          = NULL;
jmethodID juaapi_classnew       = NULL;
jmethodID juaapi_classindex     = NULL;
jmethodID juaapi_classinvoke    = NULL;
jmethodID juaapi_classsiginvoke = NULL;
jmethodID juaapi_classnewindex  = NULL;
jmethodID juaapi_objectindex    = NULL;
jmethodID juaapi_objectinvoke   = NULL;
jmethodID juaapi_objsiginvoke   = NULL;
jmethodID juaapi_objectnewindex = NULL;
jmethodID juaapi_arraynew       = NULL;
jmethodID juaapi_arraylen       = NULL;
jmethodID juaapi_arrayindex     = NULL;
jmethodID juaapi_arraynewindex  = NULL;
jmethodID juaapi_threadnewid    = NULL;
jmethodID juaapi_freethreadid   = NULL;
jmethodID juaapi_luaify         = NULL;
jmethodID juaapi_import         = NULL;
jmethodID juaapi_proxy          = NULL;
jmethodID juaapi_unwrap         = NULL;
jmethodID juaapi_load           = NULL;
jmethodID juaapi_loadmodule     = NULL;
jmethodID juaapi_loadlib        = NULL;
jmethodID juaapi_allocatedirect = NULL;
// java.lang.Throwable
jclass java_lang_throwable_class = NULL;
jmethodID throwable_tostring     = NULL;

static JavaVM * javaVm = NULL;
static jint jniEnvVersion;

int updateJNIEnv(JNIEnv * env);

/**
 * The new panic function that panics the JVM
 */
int fatalError(lua_State * L) {
  const char * msg = lua_tostring(L, -1);
  if (msg == NULL) {
    msg = "(non-string panic)";
  }
  if (javaVm != NULL) {
    JNIEnv * env = NULL;
    if (javaVm->GetEnv((void **) &env, jniEnvVersion) == JNI_OK && env != NULL) {
      env->FatalError(msg);
      return 0;
    }
  }
  fprintf(stderr, "Lua panic: %s\n", msg);
  abort();
  return 0;
}

/**
 * Returns a global reference to the class matching the name
 *
 * Exceptions on the Java side is not cleared (NoClassDefFoundError, for example).
 */
jclass bindJavaClass(JNIEnv * env, const char * name) {
  jclass tempClass = env->FindClass(name);
  if (tempClass == NULL) {
    return NULL;
  }
  jclass classRef = (jclass) env->NewGlobalRef(tempClass);
  env->DeleteLocalRef(tempClass);
  return classRef;
}

/**
 * Returns the methodID
 */
jmethodID bindJavaStaticMethod(JNIEnv * env, jclass c, const char * name, const char * sig) {
  jmethodID id = env->GetStaticMethodID(c, name, sig);
  if (id == NULL) {
    return NULL;
  }
  return id;
}

/**
 * Returns the methodID
 */
jmethodID bindJavaMethod(JNIEnv * env, jclass c, const char * name, const char * sig) {
  jmethodID id = env->GetMethodID(c, name, sig);
  if (id == NULL) {
    return NULL;
  }
  return id;
}



// TODO: switch to reinterpret_cast<jclass> etc.
/**
 * Init JNI cache bindings
 * See AbstractLua.java
 * Returns zero if completed without errors
 */
int initBindings(JNIEnv * env) {
  if (updateJNIEnv(env) != 0) {
    return -1;
  }

  if (initBoxingBindings(env) != 0) {
    return -1;
  }

  java_lang_throwable_class = bindJavaClass(env, "java/lang/Throwable");
  if (java_lang_throwable_class == NULL) {
    return -1;
  }
  throwable_tostring = bindJavaMethod(env, java_lang_throwable_class,
          "toString", "()Ljava/lang/String;");
  if (throwable_tostring == NULL) {
    return -1;
  }

  juaapi_class = bindJavaClass(env, "party/iroiro/luajava/JuaAPI");
  if (juaapi_class == NULL) {
    return -1;
  }
  juaapi_classnew = bindJavaStaticMethod(env, juaapi_class,
          "classNew", "(ILjava/lang/Object;J)I");
  juaapi_classindex = bindJavaStaticMethod(env, juaapi_class,
          "classIndex", "(ILjava/lang/Class;Ljava/lang/String;)I");
  juaapi_classinvoke = bindJavaStaticMethod(env, juaapi_class,
          "classInvoke", "(ILjava/lang/Class;Ljava/lang/String;J)I");
  juaapi_classsiginvoke = bindJavaStaticMethod(env, juaapi_class,
          "classInvoke", "(ILjava/lang/Class;Ljava/lang/String;Ljava/lang/String;J)I");
  juaapi_classnewindex = bindJavaStaticMethod(env, juaapi_class,
          "classNewIndex", "(ILjava/lang/Class;Ljava/lang/String;)I");
  juaapi_objectindex = bindJavaStaticMethod(env, juaapi_class,
          "objectIndex", "(ILjava/lang/Object;Ljava/lang/String;)I");
  juaapi_objectinvoke = bindJavaStaticMethod(env, juaapi_class,
          "objectInvoke", "(ILjava/lang/Object;Ljava/lang/String;J)I");
  juaapi_objsiginvoke = bindJavaStaticMethod(env, juaapi_class,
          "objectInvoke", "(ILjava/lang/Object;Ljava/lang/String;Ljava/lang/String;J)I");
  juaapi_objectnewindex = bindJavaStaticMethod(env, juaapi_class,
          "objectNewIndex", "(ILjava/lang/Object;Ljava/lang/String;)I");
  juaapi_arraynew = bindJavaStaticMethod(env, juaapi_class,
          "arrayNew", "(ILjava/lang/Object;I)I");
  juaapi_arraylen = bindJavaStaticMethod(env, juaapi_class,
          "arrayLength", "(Ljava/lang/Object;)I");
  juaapi_arrayindex = bindJavaStaticMethod(env, juaapi_class,
          "arrayIndex", "(ILjava/lang/Object;I)I");
  juaapi_arraynewindex = bindJavaStaticMethod(env, juaapi_class,
          "arrayNewIndex", "(ILjava/lang/Object;I)I");
  juaapi_threadnewid = bindJavaStaticMethod(env, juaapi_class,
          "threadNewId", "(IJ)I");
  juaapi_freethreadid = bindJavaStaticMethod(env, juaapi_class,
          "freeThreadId", "(I)I");
  juaapi_luaify = bindJavaStaticMethod(env, juaapi_class,
          "luaify", "(I)I");
  juaapi_import = bindJavaStaticMethod(env, juaapi_class,
          "javaImport", "(ILjava/lang/String;)I");
  juaapi_proxy = bindJavaStaticMethod(env, juaapi_class,
          "proxy", "(I)I");
  juaapi_unwrap = bindJavaStaticMethod(env, juaapi_class,
          "unwrap", "(ILjava/lang/Object;)I");
  juaapi_load = bindJavaStaticMethod(env, juaapi_class,
          "load", "(ILjava/lang/String;)I");
  juaapi_loadmodule = bindJavaStaticMethod(env, juaapi_class,
          "loadModule", "(ILjava/lang/String;)I");
  juaapi_loadlib = bindJavaStaticMethod(env, juaapi_class,
          "loadLib", "(ILjava/lang/String;Ljava/lang/String;)I");
  juaapi_allocatedirect = bindJavaStaticMethod(env, juaapi_class,
          "allocateDirect", "(I)Ljava/nio/ByteBuffer;");
  if (juaapi_classnew == NULL
      || juaapi_classindex == NULL
      || juaapi_classinvoke == NULL
      || juaapi_classsiginvoke == NULL
      || juaapi_classnewindex == NULL
      || juaapi_objectindex == NULL
      || juaapi_objectinvoke == NULL
      || juaapi_objsiginvoke == NULL
      || juaapi_objectnewindex == NULL
      || juaapi_arraynew == NULL
      || juaapi_arraylen == NULL
      || juaapi_arrayindex == NULL
      || juaapi_arraynewindex == NULL
      || juaapi_threadnewid == NULL
      || juaapi_freethreadid == NULL
      || juaapi_luaify == NULL
      || juaapi_import == NULL
      || juaapi_proxy == NULL
      || juaapi_unwrap == NULL
      || juaapi_load == NULL
      || juaapi_loadmodule == NULL
      || juaapi_loadlib == NULL
      || juaapi_allocatedirect == NULL) {
    return -1;
  } else {
    return 0;
  }
}

#define LUA_METAFIELD_EQ "__eq"
#define LUA_METAFIELD_GC "__gc"
#define LUA_METAFIELD_LEN "__len"
#define LUA_METAFIELD_CALL "__call"
#define LUA_METAFIELD_INDEX "__index"
#define LUA_METAFIELD_NEWINDEX "__newindex"
static JavaUdata * luaJ_testudata_raw(lua_State * L, int ud) {
  if (lua_type(L, ud) != LUA_TUSERDATA) {
    return NULL;
  }
  if ((size_t) luaJ_len(L, ud) != sizeof(JavaUdata)) {
    return NULL;
  }
  JavaUdata * u = (JavaUdata *) lua_touserdata(L, ud);
  if (u == NULL) {
    return NULL;
  }
  if (u->tag != JAVA_OBJECT_META_REGISTRY &&
      u->tag != JAVA_CLASS_META_REGISTRY &&
      u->tag != JAVA_ARRAY_META_REGISTRY) {
    return NULL;
  }
  return u;
}

static int gc(lua_State * L) {
  JavaUdata * u = luaJ_testudata_raw(L, 1);
  if (u == NULL) {
    return luaL_argerror(L, 1, "expecting a jarray/jclass/jobject");
  }
  if (u->ref != NULL) {
    jobject ref = u->ref;
    u->ref = NULL;
    JNIEnv * env = getJNIEnv(L);
    env->DeleteGlobalRef(ref);
  }
  return 0;
}
/**
 * Inits JAVA_CLASS_META_REGISTRY, JAVA_OBJECT_META_REGISTRY
 */
void initMetaRegistry(lua_State * L) {
  if (luaL_newmetatable(L, JAVA_CLASS_META_REGISTRY) == 1) {
    lua_pushcfunction(L, &gc);
    lua_setfield(L, -2, LUA_METAFIELD_GC);
    lua_pushcfunction(L, &jclassIndex);
    lua_setfield(L, -2, LUA_METAFIELD_INDEX);
    lua_pushcfunction(L, &jclassNewIndex);
    lua_setfield(L, -2, LUA_METAFIELD_NEWINDEX);
    lua_pushcfunction(L, &jclassCall);
    lua_setfield(L, -2, LUA_METAFIELD_CALL);
    lua_pushcfunction(L, &jobjectEquals);
    lua_setfield(L, -2, LUA_METAFIELD_EQ);
  }
  lua_pop(L, 1);

  if (luaL_newmetatable(L, JAVA_OBJECT_META_REGISTRY) == 1) {
    lua_pushcfunction(L, &gc);
    lua_setfield(L, -2, LUA_METAFIELD_GC);
    lua_pushcfunction(L, &jobjectIndex);
    lua_setfield(L, -2, LUA_METAFIELD_INDEX);
    lua_pushcfunction(L, &jobjectNewIndex);
    lua_setfield(L, -2, LUA_METAFIELD_NEWINDEX);
    lua_pushcfunction(L, &jobjectEquals);
    lua_setfield(L, -2, LUA_METAFIELD_EQ);
  }
  lua_pop(L, 1);

  if (luaL_newmetatable(L, JAVA_ARRAY_META_REGISTRY) == 1) {
    lua_pushcfunction(L, &gc);
    lua_setfield(L, -2, LUA_METAFIELD_GC);
    lua_pushcfunction(L, &jarrayLength);
    lua_setfield(L, -2, LUA_METAFIELD_LEN);
    lua_pushcfunction(L, &jarrayIndex);
    lua_setfield(L, -2, LUA_METAFIELD_INDEX);
    lua_pushcfunction(L, &jarrayNewIndex);
    lua_setfield(L, -2, LUA_METAFIELD_NEWINDEX);
    lua_pushcfunction(L, &jobjectEquals);
    lua_setfield(L, -2, LUA_METAFIELD_EQ);
  }
  lua_pop(L, 1);

  if (luaL_newmetatable(L, JAVA_PACKAGE_META_REGISTRY) == 1) {
    /* Lua:
     *   - self: A table, with self[1] pre-filled with an integer,
     *           self[2] pre-filled with a package / class name,
     *           Used cache results.
     *   - name: the inner package / class name
     */
    lua_pushcfunction(L, &jpackageImport);
    lua_setfield(L, -2, LUA_METAFIELD_INDEX);
    lua_pushcfunction(L, &javaImport);
    lua_setfield(L, -2, "__import");
    /* jclassNewIndex will always produces an error:
     * we prevent direct writes to table fields
     */
    lua_pushcfunction(L, &jclassNewIndex);
    lua_setfield(L, -2, LUA_METAFIELD_NEWINDEX);
  }
  lua_pop(L, 1);
}

int getMainThreadId(lua_State * L) {
  luaL_checkstack(L, 1, "No more stack space available");
  lua_pushstring(L, JAVA_STATE_INDEX);
  lua_rawget(L, LUA_REGISTRYINDEX);
  int i = lua_tointeger(L, -1);
  lua_pop(L, 1);
  return i;
}

int createNewId(lua_State * L) {
  luaL_checkstack(L, 2, "No more stack space available");
  int mainId = getMainThreadId(L);
  JNIEnv * env = getJNIEnv(L);
  jint lid = env->CallStaticIntMethod(juaapi_class, juaapi_threadnewid, mainId, (jlong) (uintptr_t) L);
  checkOrError(env, L, lid);
  lua_pushthread(L);
  lua_pushinteger(L, lid);
  lua_settable(L, LUA_REGISTRYINDEX);
  return (int) lid;
}

void luaJ_removestateindex(lua_State * L) {
  if (lua_pushthread(L) != 1) {
    lua_pushnil(L);
    lua_rawset(L, LUA_REGISTRYINDEX);
  } else {
    /* Main thread */
    lua_pop(L, 1);
  }
}

int getStateIndex(lua_State * L) {
  luaL_checkstack(L, 1, "No more stack space available");
  lua_Integer stateIndex;
  if (lua_pushthread(L) == 1) {
    /* Main thread */
    lua_pop(L, 1);
    stateIndex = getMainThreadId(L);
  } else {
    /* Or else use the thread itself as key */
    lua_rawget(L, LUA_REGISTRYINDEX);
    if (lua_isnil(L, -1)) {
      /*
       * Wow, it is a thread created on the Lua side,
       * i.e., no id is assigned yet.
       */
      lua_pop(L, 1);
      stateIndex = createNewId(L);
    } else {
      stateIndex = lua_tointeger(L, -1);
      lua_pop(L, 1);
    }
  }
  return (int) stateIndex;
}

int updateJNIEnv(JNIEnv * env) {
  if (env->GetJavaVM(&javaVm) == 0) {
    jniEnvVersion = env->GetVersion();
    return 0;
  } else {
    return -1;
  }
}

JNIEnv * getJNIEnv(lua_State * L) {
  if (javaVm != NULL) {
    JNIEnv * env;
    int result = javaVm->GetEnv((void **) &env, jniEnvVersion);
    if (result == JNI_OK) {
      return env;
    } else {
      luaL_error(L, "Unable to get JNIEnv pointer: Code %d", result);
      return NULL;
    }
  } else {
    luaL_error(L, "Unable to get JavaVM pointer");
    return NULL;
  }
}

lua_State * luaJ_newthread(lua_State * L, int lid) {
    lua_State * K = lua_newthread(L);
    /* This also prevents the thread from being garbage collected */
    lua_pushthread(K);
    lua_pushinteger(K, lid);
    lua_settable(K, LUA_REGISTRYINDEX);
    return K;
}

void luaJ_pushobject(JNIEnv * env, lua_State * L, jobject obj) {
    pushJ<JAVA_OBJECT_META_REGISTRY>(env, L, obj);
}

void luaJ_pushclass(JNIEnv * env, lua_State * L, jobject clazz) {
    pushJ<JAVA_CLASS_META_REGISTRY>(env, L, clazz);
}

void luaJ_pusharray(JNIEnv * env, lua_State * L, jobject array) {
    pushJ<JAVA_ARRAY_META_REGISTRY>(env, L, array);
}

jobject luaJ_toobject(lua_State * L, int index) {
    JavaUdata * u = luaJ_testudata(L, index);
    return u == NULL ? NULL : u->ref;
}

int luaJ_isobject(lua_State * L, int index) {
    return luaJ_toobject(L, index) != NULL;
}

void luaJ_pushfunction(JNIEnv * env, lua_State * L, jobject func) {
  luaJ_pushobject(env, L, func);
  if (lua_isnil(L, -1)) {
    return;
  }
  lua_pushcclosure(L, &jfunctionWrapper, 1);
}

void luaJ_pushlstring(lua_State * L, unsigned char * buffer, int start, int size) {
  if (buffer == NULL || start < 0 || size < 0) {
    lua_pushnil(L);
    return;
  }
  lua_pushlstring(L, ((const char *) buffer) + start, (size_t) size);
}

int luaJ_loadbuffer(lua_State * L, unsigned char * buffer, int start, int size, const char * name) {
    if (buffer == NULL || start < 0 || size < 0) {
        lua_pushliteral(L, "invalid buffer or range");
        return LUA_ERRRUN;
    }
    return luaL_loadbuffer(L, ((const char *) buffer) + start, (size_t) size, name);
}

int luaJ_dobuffer(lua_State * L, unsigned char * buffer, int start, int size, const char * name) {
    if (buffer == NULL || start < 0 || size < 0) {
        lua_pushliteral(L, "invalid buffer or range");
        return LUA_ERRRUN;
    }
    return (luaL_loadbuffer(L, ((const char *) buffer) + start, (size_t) size, name) || lua_pcall(L, 0, LUA_MULTRET, 0));
}

int luaJ_insertloader(lua_State * L, const char * searchers) {
  lua_getglobal(L, "package");
  if (!lua_istable(L, -1)) {
    lua_pop(L, 1);
    return -1;
  }
  lua_getfield(L, -1, searchers);
  if (lua_istable(L, -1) == 0) {
    lua_pop(L, 2);
    return -1;
  }
  int len = luaJ_len(L, -1);
  lua_pushcfunction(L, &jmoduleLoad);
  lua_rawseti(L, -2, len + 1);
  lua_pushcfunction(L, &jloadModule);
  lua_rawseti(L, -2, len + 2);
  lua_pop(L, 2);
  return 0;
}

JavaUdata * luaJ_testudata(lua_State * L, int ud) {
  JavaUdata * u = luaJ_testudata_raw(L, ud);
  return (u != NULL && u->ref != NULL) ? u : NULL;
}

JavaUdata * luaJ_testudata(lua_State * L, int ud, const char * reg) {
  JavaUdata * u = luaJ_testudata(L, ud);
  return (u != NULL && u->tag == reg) ? u : NULL;
}

jobject * luaJ_checkudata(lua_State * L, int ud) {
  JavaUdata * u = luaJ_testudata(L, ud);
  if (u == NULL) {
    luaL_argerror(L, ud, "expecting a jarray/jclass/jobject");
    return NULL;
  }
  return &u->ref;
}

jobject * luaJ_checkudata(lua_State * L, int ud, const char * reg) {
  JavaUdata * u = luaJ_testudata(L, ud);
  if (u == NULL) {
    luaL_argerror(L, ud, "expecting a jarray/jclass/jobject");
    return NULL;
  }
  if (u->tag != reg) {
    luaL_argerror(L, ud, reg);
    return NULL;
  }
  return &u->ref;
}

void luaJ_gc(lua_State * L) {
  lua_gc(L, LUA_GCCOLLECT, 0);
}

static jint nextCapacity(jint capacity, jint size) {
  if (capacity <= 0) {
    return -1;
  }
  while (capacity < size) {
    if (capacity > INT_MAX / 2) {
      return size;
    }
    capacity *= 2;
  }
  return capacity;
}

struct DumpBuffer {
  unsigned char * buffer = NULL;
  jint size = 0;
  jint capacity = 0;
};

int dumpBufferWriter(lua_State * L, const void * p, size_t sz, void * ud) {
  if (p == NULL || sz == 0) {
    // Lua 5.5 end signal
    return 0;
  }
  DumpBuffer * dump = (DumpBuffer *) ud;
  if (sz > (size_t) (INT_MAX - dump->size)) {
    /* Overflows */
    return 1;
  }
  jint size = dump->size + (jint) sz;
  if (size > dump->capacity) {
    jint capacity = nextCapacity(dump->capacity, size);
    if (capacity < size) {
      /* Overflows */
      return 1;
    }
    void * buffer = realloc(dump->buffer, (size_t) capacity);
    if (buffer == NULL) {
      return 1;
    }
    dump->capacity = capacity;
    dump->buffer = (unsigned char *) buffer;
  }
  memcpy(dump->buffer + dump->size, p, sz);
  dump->size = size;
  return 0;
}

static jobject toBuffer(JNIEnv * env, lua_State * L, const void * ptr, jint size) {
  jobject buffer = env->CallStaticObjectMethod(juaapi_class, juaapi_allocatedirect, (jint) size);
  if (checkIfError(env, L)) {
    lua_pop(L, 1);
    return NULL;
  }
  if (buffer == NULL) {
    return NULL;
  }
  if (size > 0) {
    void * addr = env->GetDirectBufferAddress(buffer);
    if (addr == NULL) {
      return NULL;
    }
    memcpy(addr, ptr, (size_t) size);
  }
  return buffer;
}

jobject luaJ_dumptobuffer(lua_State * L) {
  DumpBuffer dump;
  dump.size = 0;
  dump.capacity = 4096;
  dump.buffer = (unsigned char *) malloc((size_t) dump.capacity);
  if (dump.buffer == NULL) {
    return NULL;
  }
  if (luaJ_dump(L, dumpBufferWriter, &dump)) {
    free(dump.buffer);
    return NULL;
  }
  JNIEnv * env = getJNIEnv(L);
  jobject buffer = toBuffer(env, L, dump.buffer, dump.size);
  free(dump.buffer);
  return buffer;
}

jobject luaJ_tobuffer(lua_State * L, int i) {
  size_t len;
  const char * str = lua_tolstring(L, i, &len);
  if (str == NULL || len > (size_t) INT_MAX) {
    return NULL;
  }
  JNIEnv * env = getJNIEnv(L);
  return toBuffer(env, L, str, (jint) len);
}

jobject luaJ_todirectbuffer(lua_State * L, int i) {
  size_t len;
  const void * str = lua_tolstring(L, i, &len);
  if (str == NULL) {
    return NULL;
  }
  JNIEnv * env = getJNIEnv(L);
  /* Have to const_cast. We are to use it "asReadOnlyBuffer" on the Java side. */
  jobject buffer = env->NewDirectByteBuffer(const_cast<void *>(str), (jlong) len);
  if (checkIfError(env, L)) {
    lua_pop(L, 1);
    return NULL;
  }
  return buffer;
}

/**
 * JNIEnv->NewStringUTF assumes modified UTF-8. However, most strings in Lua are UTF-8
 * (or maybe other encodings, but, anyway, never modified UTF-8).
 * So we manually convert from UTF-8 to Java strings here.
 */
jstring luaJ_newstring(JNIEnv * env, const char * str) {
  if (str == NULL) {
    return NULL;
  }
  const unsigned char * p = (const unsigned char *) str;
  while (*p != 0 && *p < 0x80) {
    p++;
  }
  if (*p == 0) {
    return env->NewStringUTF(str);
  }

  size_t byteLen = (size_t) (p - (const unsigned char *) str) + strlen((const char *) p);
  jchar stackBuf[256] = {};
  jchar * buf = byteLen <= 256 ? stackBuf : (jchar *) malloc(byteLen * sizeof(jchar));
  if (buf == NULL) {
    return NULL;
  }

  jsize outLen = 0;
  const unsigned char * s = (const unsigned char *) str;
  const unsigned char * end = s + byteLen;
  while (s < end) {
    unsigned char b0 = *s;
    if (b0 < 0x80) {
      buf[outLen++] = (jchar) b0;
      s += 1;
    } else if ((b0 & 0xE0) == 0xC0 && s + 1 < end && (s[1] & 0xC0) == 0x80) {
      uint32_t cp = ((uint32_t) (b0 & 0x1F) << 6) | (uint32_t) (s[1] & 0x3F);
      buf[outLen++] = (jchar) cp;
      s += 2;
    } else if ((b0 & 0xF0) == 0xE0 && s + 2 < end && (s[1] & 0xC0) == 0x80 && (s[2] & 0xC0) == 0x80) {
      uint32_t cp = ((uint32_t) (b0 & 0x0F) << 12) | ((uint32_t) (s[1] & 0x3F) << 6) | (uint32_t) (s[2] & 0x3F);
      buf[outLen++] = (jchar) cp;
      s += 3;
    } else if ((b0 & 0xF8) == 0xF0 && s + 3 < end && (s[1] & 0xC0) == 0x80 && (s[2] & 0xC0) == 0x80 && (s[3] & 0xC0) == 0x80) {
      uint32_t cp = ((uint32_t) (b0 & 0x07) << 18) | ((uint32_t) (s[1] & 0x3F) << 12) | ((uint32_t) (s[2] & 0x3F) << 6) | (uint32_t) (s[3] & 0x3F);
      if (cp >= 0x10000 && cp <= 0x10FFFF) {
        cp -= 0x10000;
        buf[outLen++] = (jchar) (0xD800 + (cp >> 10));
        buf[outLen++] = (jchar) (0xDC00 + (cp & 0x3FF));
      } else {
        buf[outLen++] = 0xFFFD;
      }
      s += 4;
    } else {
      buf[outLen++] = 0xFFFD;
      s += 1;
    }
  }

  jstring result = env->NewString(buf, outLen);
  if (buf != stackBuf) {
    free(buf);
  }
  return result;
}

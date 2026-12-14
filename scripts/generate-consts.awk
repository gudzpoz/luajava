# awk -f scripts/generate-consts.awk lua51/jni/lua51/src/lua.h lua51/jni/lua51/src/lauxlib.h \
# > lua51/src/main/java/party/iroiro/luajava/lua51/Lua51Consts.java
# awk -f scripts/generate-consts.awk luajit/jni/luajit/src/lua.h luajit/jni/luajit/src/lauxlib.h \
# > luajit/src/main/java/party/iroiro/luajava/luajit/LuaJitConsts.java
# for v in 52 53 54 55; do
#   awk -f scripts/generate-consts.awk lua$v/jni/lua$v/lua.h lua$v/jni/lua$v/lauxlib.h \
#   > lua$v/src/main/java/party/iroiro/luajava/lua$v/Lua${v}Consts.java;
# done

BEGIN {
  print("package party.iroiro.luajava;");
  print("");
  print("/**");
  print(" * Generated with <code>generate-consts.awk</code>:");
  print(" * <pre><code>awk -f scripts/generate-consts.awk \\");
  print(" *     .../lua.h \\");
  print(" *     .../lauxlib.h \\");
  print(" *     &gt; .../party/iroiro/jua/...Consts.java</code></pre>");
  print(" */");
  print("public abstract class Consts {");
}

/^#define\s+\w+\s+((-?(0x)?[0-9a-fA-F]+)|(\(-?(0x)?[0-9a-fA-F]+\))|(\(LUA_ERRERR\+1\)))$/ {
  print("    /**");
  print("     * Generated from " FILENAME " (line " NR "):");
  print("     * <pre><code>" $0 "</code></pre>");
  print("     */");
  print("    public static final int " $2 " = " $3";");
  print("");
}

/^#define\s+\w+\s+"[^"]+"$/ {
  raw = $0;
  gsub(/&/, "&amp;");
  print("    /**");
  print("     * Generated from " FILENAME " (line " NR "):");
  print("     * <pre><code>" $0 "</code></pre>");
  print("     */");
  $0 = raw;
  $1 = "    public static final String";
  $2 = $2 " =";
  gsub(/\\x1b/, "\\u001b");
  print($0 ";");
  print("");
}

END {
  print("}");
}

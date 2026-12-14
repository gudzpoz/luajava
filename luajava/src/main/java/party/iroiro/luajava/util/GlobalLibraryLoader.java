package party.iroiro.luajava.util;

import com.badlogic.gdx.jnigen.commons.HostDetection;
import com.badlogic.gdx.jnigen.commons.Os;
import com.badlogic.gdx.jnigen.loader.SharedLibraryLoadRuntimeException;
import com.badlogic.gdx.jnigen.loader.SharedLibraryLoader;
import party.iroiro.luajava.LuaNatives;

import java.io.*;
import java.util.HashSet;
import java.util.Set;

/**
 * A class support loading classes with {@code RTLD_GLOBAL}.
 *
 * <h2>{@link SharedLibraryLoader} Internals</h2>
 *
 * <ul>
 *     <li>{@link SharedLibraryLoader#load(String)}
 *     <ul>
 *         <li>Uses {@link SharedLibraryLoader#mapLibraryName(String)} to get the filename of the library.</li>
 *         <li>Calls {@link System#loadLibrary(String)} on Android.</li>
 *         <li>Calls private {@code SharedLibraryLoader#loadFile(String)} on other platforms.</li>
 *     </ul>
 *     </li>
 *     <li>{@code SharedLibraryLoader#loadFile(String)} (private)
 *     <ul>
 *         <li>Writes to temporary paths: (tries in the following order)
 *         <ul>
 *             <li>{@code {java.io.tmpdir}/libgdx{username}/{crc}/{filename}}</li>
 *             <li>{@code File.createTempFile({crc}, null)}</li>
 *             <li>{@code {user.home}/.libgdx/{crc}/{filename}}</li>
 *             <li>{@code ./.temp/{crc}/{filename}}</li>
 *         </ul>
 *         </li>
 *         <li>Defaults to {@code {java.library.path}/{filename}}</li>
 *     </ul>
 *     </li>
 * </ul>
 *
 * <p>Most of the code above is private, and we have to work around this a bit.</p>
 */
public class GlobalLibraryLoader {
    private final static SharedLibraryLoader loader = new SharedLibraryLoader();
    private static final Set<Class<? extends LuaNatives>> loadedNatives = new HashSet<>();
    private static Class<? extends LuaNatives> globalNative = null;

    private static InputStream readFile(String path) {
        InputStream input = SharedLibraryLoader.class.getClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new SharedLibraryLoadRuntimeException("Unable to read file for extraction: " + path);
        }
        return input;
    }

    /**
     * Loads a library and returns the path to it.
     *
     * @param libraryName the name of the library (without prefix or suffix)
     * @return the extracted path
     */
    public static String load(String libraryName) {
        if (HostDetection.os == Os.Windows) {
            return loadWindows(libraryName);
        }

        loader.load(libraryName);
        if (HostDetection.os == Os.IOS) {
            return "";
        }
        String fileName = loader.mapLibraryName(libraryName);
        if (HostDetection.os == Os.Android) {
            return fileName;
        }

        String sourceCrc = loader.crc(readFile(fileName));
        File[] paths = {
                new File(
                        System.getProperty("java.io.tmpdir") + "/libgdx"
                        + System.getProperty("user.name") + "/" + sourceCrc,
                        fileName
                ),
                new File(
                        System.getProperty("user.home") + "/.libgdx/" + sourceCrc,
                        fileName
                ),
                new File(".temp/" + sourceCrc, fileName),
        };
        for (File path : paths) {
            if (isMatchingFile(path, sourceCrc)) {
                return path.toString();
            }
        }
        throw new SharedLibraryLoadRuntimeException("Unable to locate the library path");
    }

    private static boolean isMatchingFile(File path, String sourceCrc) {
        if (!path.exists()) {
            return false;
        }
        try (FileInputStream in = new FileInputStream(path)) {
            return sourceCrc.equals(loader.crc(in));
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String getDllName(String libraryName) {
        String names = System.getProperty("LUAJAVA_WINDOWS_DLL_NAMES");
        if (names != null) {
            String prefix = libraryName + "=";
            for (String entry : names.split(";")) {
                if (entry.startsWith(prefix)) {
                    return entry.substring(prefix.length());
                }
            }
        }
        return libraryName + ".dll";
    }

    /**
     * Loads a Lua library on Windows
     *
     * <p>
     * On Windows, it seems that most libraries linked against Lua embed the DLL filename,
     * which means we have to rename jnigen's {@code lua5164.dll} into {@code lua51.dll},
     * for example.
     * </p>
     *
     * @param libraryName the library name passed to {@link SharedLibraryLoader::load}
     * @return the extracted file path, which is only used on Linux (RTLD) for now
     */
    private static String loadWindows(String libraryName) {
        synchronized (SharedLibraryLoader.class) {
            String sourcePath = loader.mapLibraryName(libraryName);
            String sourceCrc = loader.crc(readFile(sourcePath));
            File targetDir = new File(
                    System.getProperty("java.io.tmpdir"),
                    "libgdx" + System.getProperty("user.name") + "/" + sourceCrc
            );
            String targetName = getDllName(libraryName);
            File targetFile = new File(targetDir, targetName);

            if (SharedLibraryLoader.isLoaded(libraryName)) {
                return targetFile.toString();
            }
            try {
                if (!isMatchingFile(targetFile, sourceCrc)) {
                    targetDir.mkdirs();
                    File tmpFile = File.createTempFile(targetName + ".", ".tmp", targetDir);
                    try {
                        try (InputStream in = readFile(sourcePath);
                             FileOutputStream out = new FileOutputStream(tmpFile)) {
                            byte[] buf = new byte[4096];
                            int len;
                            while ((len = in.read(buf)) != -1) {
                                out.write(buf, 0, len);
                            }
                        }
                        if (!tmpFile.renameTo(targetFile) && !isMatchingFile(targetFile, sourceCrc)) {
                            targetFile.delete();
                            if (!tmpFile.renameTo(targetFile) && !isMatchingFile(targetFile, sourceCrc)) {
                                throw new IOException("Unable to move extracted library to " + targetFile);
                            }
                        }
                    } finally {
                        if (tmpFile.exists()) {
                            tmpFile.delete();
                        }
                    }
                }
                System.load(targetFile.getAbsolutePath());
                SharedLibraryLoader.setLoaded(libraryName);
                return targetFile.toString();
            } catch (Throwable ex) {
                throw new RuntimeException("Failed to load " + sourcePath + " as " + targetName, ex);
            }
        }
    }

    /**
     * Marks natives of a certain version as loaded, used to prevent JVM crashes from incompatible symbols.
     *
     * @param natives the natives to be loaded
     * @param global  whether the natives are to be loaded globally
     */
    public synchronized static void register(Class<? extends LuaNatives> natives, boolean global) {
        if (global) {
            if (globalNative == natives) {
                return;
            }
            if (globalNative != null) {
                throw new SharedLibraryLoadRuntimeException(
                        "Global library " + globalNative.getName()
                        + " already loaded when loading " + natives.getName() + " globally"
                );
            }
            if (loadedNatives.size() > 1 || (loadedNatives.size() == 1 && !loadedNatives.contains(natives))) {
                Class<? extends LuaNatives> other = loadedNatives.iterator().next();
                throw new SharedLibraryLoadRuntimeException(
                        "Library " + other.getName()
                        + " already loaded when loading " + natives.getName() + " globally"
                );
            }
            loadedNatives.add(natives);
            globalNative = natives;
        } else {
            if (globalNative != null && globalNative != natives) {
                throw new SharedLibraryLoadRuntimeException(
                        "Global library " + globalNative.getName()
                        + " already loaded when loading " + natives.getName()
                );
            }
            loadedNatives.add(natives);
        }
    }
}

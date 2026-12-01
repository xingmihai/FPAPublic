package fpa.core;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import fpa.bridge.MemoryClassLoader;
import fpa.hook.FPAHook;
import sun.misc.CompoundEnumeration;

/**
 * FPAClassLoader 加载器，负责资源或模块装载逻辑。
 */
public class FPAClassLoader extends MemoryClassLoader {
    private static final String TAG = "FPAClassLoader";
    private String apkPath;
    private final List<File> nativeLibraryDirs = new ArrayList<>();
    private static final String zipSeparator = "!/";
    /**
     * 初始化FPAClassLoader实例。
     */
    public FPAClassLoader(ByteBuffer[] dexFiles, String librarySearchPath, ClassLoader parent, String apkPath) {
        super(dexFiles, librarySearchPath, parent);
        this.apkPath = apkPath;
    }

    /**
     * 读取AllBytes相关内容。
     */
    private static byte[] readAllBytes(InputStream inp) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = inp.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    /**
     * 获取ResourceAsStream相关信息。
     */
    @Override
    public InputStream getResourceAsStream(String name) {
        if (apkPath != null){
            try {
                JarFile jarFile = new JarFile(apkPath);
                ZipEntry entry = jarFile.getEntry(name);
                if (entry != null ) {
                    return jarFile.getInputStream(entry);
                }
            } catch (IOException ignored) { }
        }

        return super.getResourceAsStream(name);
    }

    /**
     * 加载Class相关内容。
     */
    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        var cl = findLoadedClass(name);
        if (cl != null) {
            return cl;
        }
        try {
            return Object.class.getClassLoader().loadClass(name);
        } catch (ClassNotFoundException ignored) {
        }
        ClassNotFoundException fromSuper;
        try {
            return findClass(name);
        } catch (ClassNotFoundException ex) {
            fromSuper = ex;
        }
        try {
            return getParent().loadClass(name);
        } catch (ClassNotFoundException cnfe) {
            throw fromSuper;
        }
    }

    /**
     * 查找Library相关内容。
     */
    @Override
    public String findLibrary(String libraryName) {
        var fileName = System.mapLibraryName(libraryName);
        for (var file : nativeLibraryDirs) {
            var path = file.getPath();
            if (path.contains(zipSeparator)) {
                var split = path.split(zipSeparator, 2);
                try (var jarFile = new JarFile(split[0])) {
                    var entryName = split[1] + '/' + fileName;
                    var entry = jarFile.getEntry(entryName);
                    if (entry != null && entry.getMethod() == ZipEntry.STORED) {
                        return split[0] + zipSeparator + entryName;
                    }
                } catch (IOException e) {
                    Log.e(TAG, "Can not open " + split[0], e);
                }
            } else if (file.isDirectory()) {
                var entryPath = new File(file, fileName).getPath();
                try {
                    var fd = Os.open(entryPath, OsConstants.O_RDONLY, 0);
                    Os.close(fd);
                    return entryPath;
                } catch (ErrnoException ignored) {
                }
            }
        }
        try (var jarFile = new JarFile(apkPath)) {
            var entryName = apkPath + "!/" + "lib/arm64-v8a/" + fileName;
            var entry = jarFile.getEntry("lib/arm64-v8a/" + fileName);
            if (entry != null && entry.getMethod() == ZipEntry.STORED) {
                return entryName;
            }
        } catch (IOException ignored) { }
        return null;
    }


    /**
     * 查找Resource相关内容。
     */
    @Override
    protected URL findResource(String name) {
        try {
            var urlHandler = new ClassPathURLStreamHandler(apkPath);
            var url = urlHandler.getEntryUrlOrNull(name);
            if (url == null) {
                // noinspection FinalizeCalledExplicitly
                urlHandler.finalize();
            }
            return url;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 查找Resources相关内容。
     */
    @Override
    protected Enumeration<URL> findResources(String name) {
        var result = new ArrayList<URL>();
        var url = findResource(name);
        if (url != null) result.add(url);
        return Collections.enumeration(result);
    }

    /**
     * 获取Resource相关信息。
     */
    @Override
    public URL getResource(String name) {
        var resource = Object.class.getClassLoader().getResource(name);
        if (resource != null) return resource;
        resource = findResource(name);
        if (resource != null) return resource;
        final var cl = getParent();
        return (cl == null) ? null : cl.getResource(name);
    }

    /**
     * 获取Resources相关信息。
     */
    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        @SuppressWarnings("unchecked") final var resources = (Enumeration<URL>[]) new Enumeration<?>[]{
                Object.class.getClassLoader().getResources(name),
                findResources(name),
                getParent() == null ? null : getParent().getResources(name)};
        return new CompoundEnumeration<>(resources);
    }


}

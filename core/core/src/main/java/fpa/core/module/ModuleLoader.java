package fpa.core.module;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.util.Log;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import dalvik.system.BaseDexClassLoader;
import dalvik.system.DexFile;
import fpa.core.FPAClassLoader;
import fpa.hook.AppEnv;
import fpa.hook.FPAHelper;
import fpa.hook.FPAHook;
import fpa.utils.DataUtils;

/**
 * ModuleLoader 加载器，负责资源或模块装载逻辑。
 */
public class ModuleLoader {
    private static final String TAG = "ModuleLoader";
    private static final String WRAPPER_ENTRY_CLASS = "fun.fpa.wrapper.WrapperBase";
    private static final String WRAPPER_ENTRY_METHOD = "loadModule";
    private static final String WRAPPER_DEX_DIR = "fpa/";
    private static final String[] WRAPPER_NAMES = {"xp89", "xp100", "xp101", "xp102"};
    private static final Map<String, byte[]> WRAPPER_DEX_CACHE = new android.util.ArrayMap<>();

    /**
     * 处理preloadWrapperDexes相关逻辑。
     */
    public static void preloadWrapperDexes() {
        synchronized (WRAPPER_DEX_CACHE) {
            for (String wrapperName : WRAPPER_NAMES) {
                if (WRAPPER_DEX_CACHE.containsKey(wrapperName)) {
                    continue;
                }
                try {
                    byte[] dexBytes = readSelfEntryBytes(WRAPPER_DEX_DIR + wrapperName + ".dex");
                    WRAPPER_DEX_CACHE.put(wrapperName, dexBytes);
                    FPAHook.log0(TAG, "preloaded wrapper dex " + wrapperName);
                } catch (Throwable throwable) {
                    FPAHook.log0(TAG, "preload wrapper dex failed " + wrapperName + "\n" + Log.getStackTraceString(throwable));
                }
            }
        }
    }

    /**
     * 加载Module相关内容。
     */
    public static void loadModule(RemoteModule remoteModule){
        if (remoteModule == null || TextUtils.isEmpty(remoteModule.apkPath)) {
            return;
        }
        loadModule(remoteModule.apkPath, remoteModule.packageName, remoteModule.useApiLevel);
    }

    /**
     * 加载Module相关内容。
     */
    public static void loadModule(String apkPath){
        loadModule(apkPath, null, 0);
    }

    /**
     * 加载Module相关内容。
     */
    public static void loadModule(String apkPath, String packageName, int requestedApiLevel){
        try {
            int apiLevel = requestedApiLevel > 0 ? requestedApiLevel : resolveApiLevel(apkPath, packageName);
            WrapperLoadPlan wrapperLoadPlan = createWrapperLoadPlan(apiLevel);
            FPAHook.log0(TAG, "Loading module from " + apkPath + (TextUtils.isEmpty(packageName) ? "" : ", package=" + packageName) + ", apiLevel=" + apiLevel + ", wrappers=" + Arrays.toString(wrapperLoadPlan.wrapperNames));
            ClassLoader moduleClassLoader = createModuleClassLoader(apkPath);
            injectWrapperDexes(moduleClassLoader, wrapperLoadPlan.wrapperNames);

            FPAHelper.setClassLoaderTrusted(moduleClassLoader);

            Class<?> wrapperEntry = moduleClassLoader.loadClass(WRAPPER_ENTRY_CLASS);
            Method loadMethod = wrapperEntry.getDeclaredMethod(WRAPPER_ENTRY_METHOD, String.class, ClassLoader.class);
            loadMethod.setAccessible(true);
            loadMethod.invoke(null, apkPath, moduleClassLoader);

            FPAHook.log0(TAG, "load module success path=" + apkPath + ", apiLevel=" + apiLevel + ", wrappers=" + Arrays.toString(wrapperLoadPlan.wrapperNames) + (requestedApiLevel > 0 ? ", source=request" : ", source=auto"));
        } catch (Throwable throwable) {
            FPAHook.log0(TAG, "load module failed " + apkPath + "\n" + Log.getStackTraceString(throwable));
        }
    }

    /**
     * 处理injectWrapperDexes相关逻辑。
     */
    private static void injectWrapperDexes(ClassLoader moduleClassLoader, String[] wrapperNames) throws Exception {
        for (String wrapperName : wrapperNames) {
            injectWrapperDex(moduleClassLoader, wrapperName);
        }
    }

    /**
     * 处理injectWrapperDex相关逻辑。
     */
    private static void injectWrapperDex(ClassLoader moduleClassLoader, String wrapperName) throws Exception {
        byte[] dexBytes = getWrapperDexBytes(wrapperName);

        DexFile dexFile = newInMemoryDexFile(dexBytes, moduleClassLoader);
        Object pathList = findField(BaseDexClassLoader.class, "pathList").get(moduleClassLoader);
        if (pathList == null) {
            throw new IllegalStateException("module pathList is null: " + moduleClassLoader);
        }
        Field dexElementsField = findField(pathList.getClass(), "dexElements");
        Object dexElements = dexElementsField.get(pathList);
        if (dexElements == null) {
            throw new IllegalStateException("module dexElements is null: " + moduleClassLoader);
        }
        Class<?> elementClass = Class.forName("dalvik.system.DexPathList$Element");
        Constructor<?> elementConstructor = elementClass.getConstructor(DexFile.class);
        elementConstructor.setAccessible(true);
        Object injectedElement = elementConstructor.newInstance(dexFile);
        Object newDexElements = Array.newInstance(elementClass, Array.getLength(dexElements) + 1);
        for (int i = 0; i < Array.getLength(dexElements); i++) {
            Array.set(newDexElements, i, Array.get(dexElements, i));
        }
        Array.set(newDexElements, Array.getLength(dexElements), injectedElement);
        dexElementsField.set(pathList, newDexElements);
        FPAHook.log0(TAG, "inject wrapper dex success moduleClassLoader=" + moduleClassLoader + ", wrapper=" + wrapperName);
    }

    /**
     * 获取WrapperDexBytes相关信息。
     */
    private static byte[] getWrapperDexBytes(String wrapperName) throws Exception {
        synchronized (WRAPPER_DEX_CACHE) {
            byte[] dexBytes = WRAPPER_DEX_CACHE.get(wrapperName);
            if (dexBytes != null) {
                return dexBytes;
            }
            dexBytes = readSelfEntryBytes(WRAPPER_DEX_DIR + wrapperName + ".dex");
            WRAPPER_DEX_CACHE.put(wrapperName, dexBytes);
            return dexBytes;
        }
    }

    /**
     * 处理newInMemoryDexFile相关逻辑。
     */
    private static DexFile newInMemoryDexFile(byte[] dexBytes, ClassLoader classLoader) throws Exception {
        Constructor<?> constructor = null;
        for (Constructor<?> candidate : DexFile.class.getDeclaredConstructors()) {
            Class<?>[] parameterTypes = candidate.getParameterTypes();
            if (parameterTypes.length == 3 && parameterTypes[0] == ByteBuffer[].class && parameterTypes[1] == ClassLoader.class) {
                constructor = candidate;
                break;
            }
        }
        if (constructor == null) {
            throw new IllegalStateException("DexFile(ByteBuffer[], ClassLoader, ...) constructor not found");
        }
        constructor.setAccessible(true);
        return (DexFile) constructor.newInstance(new ByteBuffer[]{ByteBuffer.wrap(dexBytes)}, classLoader, null);
    }

    /**
     * 查找Field相关内容。
     */
    private static Field findField(Class<?> ownerClass, String fieldName) throws NoSuchFieldException {
        Class<?> current = ownerClass;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    /**
     * 创建ModuleClassLoader相关内容。
     */
    private static ClassLoader createModuleClassLoader(String apkPath) throws Exception {
        List<byte[]> dexFiles = new ArrayList<>();
        try (ZipFile zipFile = new ZipFile(apkPath)) {
            for (int dexIndex = 1; ; dexIndex++) {
                String dexName = dexIndex == 1 ? "classes.dex" : "classes" + dexIndex + ".dex";
                ZipEntry dexEntry = zipFile.getEntry(dexName);
                if (dexEntry == null) {
                    break;
                }
                try (InputStream inputStream = zipFile.getInputStream(dexEntry)) {
                    dexFiles.add(DataUtils.readAllBytes(inputStream));
                }
            }
        }

        if (dexFiles.isEmpty()) {
            throw new IllegalStateException("no dex found in module apk: " + apkPath);
        }

        ByteBuffer[] dexBuffers = new ByteBuffer[dexFiles.size()];
        for (int i = 0; i < dexFiles.size(); i++) {
            dexBuffers[i] = ByteBuffer.wrap(dexFiles.get(i));
        }
        return new FPAClassLoader(dexBuffers, apkPath + "!/lib/arm64-v8a/", ModuleLoader.class.getClassLoader(), apkPath);
    }

    /**
     * 读取SelfEntryBytes相关内容。
     */
    private static byte[] readSelfEntryBytes(String entryName) throws Exception {
        try (ZipFile zipFile = new ZipFile(AppEnv.selfApk)) {
            ZipEntry entry = zipFile.getEntry(entryName);
            if (entry == null) {
                throw new IllegalStateException("missing payload entry: " + entryName);
            }
            try (InputStream inputStream = zipFile.getInputStream(entry)) {
                return DataUtils.readAllBytes(inputStream);
            }
        }
    }

    /**
     * 处理resolveApiLevel相关逻辑。
     */
    private static int resolveApiLevel(String apkPath, String packageName) {
        ModuleApiInfo info = inspectModuleApiInfo(apkPath, packageName);
        if (!info.apiLevels.isEmpty()) {
            return info.apiLevels.get(info.apiLevels.size() - 1);
        }
        if (info.modernModule) {
            return 100;
        }
        return 89;
    }

    /**
     * 创建WrapperLoadPlan相关内容。
     */
    private static WrapperLoadPlan createWrapperLoadPlan(int apiLevel) {
        if (apiLevel < 100) {
            return new WrapperLoadPlan(new String[]{"xp89"});
        }
        if (apiLevel == 100) {
            return new WrapperLoadPlan(new String[]{"xp100", "xp89"});
        }
        if (apiLevel == 101) {
            return new WrapperLoadPlan(new String[]{"xp101", "xp89"});
        }
        return new WrapperLoadPlan(new String[]{"xp102"});
    }

    /**
     * 处理inspectModuleApiInfo相关逻辑。
     */
    private static ModuleApiInfo inspectModuleApiInfo(String apkPath, String packageName) {
        ModuleApiInfo info = new ModuleApiInfo();
        try (ZipFile zipFile = new ZipFile(apkPath)) {
            ZipEntry modulePropEntry = zipFile.getEntry("META-INF/xposed/module.prop");
            if (modulePropEntry != null) {
                info.modernModule = true;
                try (InputStream inputStream = zipFile.getInputStream(modulePropEntry)) {
                    Properties properties = new Properties();
                    properties.load(inputStream);
                    info.modernMinApiLevel = parseInt(properties.getProperty("minApiVersion"));
                    info.modernTargetApiLevel = parseInt(properties.getProperty("targetApiVersion"));
                }
            }
            info.legacyModule = zipFile.getEntry("assets/xposed_init") != null;
        } catch (Exception e) {
            FPAHook.log0(TAG, "inspect module config failed " + apkPath + "\n" + Log.getStackTraceString(e));
        }

        int installedLegacyApi = readInstalledLegacyApiLevel(packageName);
        if (installedLegacyApi <= 0) {
            installedLegacyApi = readArchiveLegacyApiLevel(apkPath);
        }
        info.legacyApiLevel = installedLegacyApi;

        info.buildAvailableApiLevels();
        return info;
    }

    /**
     * 读取InstalledLegacyApiLevel相关内容。
     */
    private static int readInstalledLegacyApiLevel(String packageName) {
        if (TextUtils.isEmpty(packageName) || AppEnv.appContext == null) {
            return 0;
        }
        try {
            PackageManager packageManager = AppEnv.appContext.getPackageManager();
            PackageInfo packageInfo = packageManager.getPackageInfo(packageName, PackageManager.GET_META_DATA);
            if (packageInfo != null && packageInfo.applicationInfo != null) {
                return readLegacyApiLevel(packageInfo.applicationInfo);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /**
     * 读取ArchiveLegacyApiLevel相关内容。
     */
    private static int readArchiveLegacyApiLevel(String apkPath) {
        if (AppEnv.appContext == null) {
            return 0;
        }
        try {
            PackageManager packageManager = AppEnv.appContext.getPackageManager();
            PackageInfo packageInfo = packageManager.getPackageArchiveInfo(apkPath, PackageManager.GET_META_DATA);
            if (packageInfo != null && packageInfo.applicationInfo != null) {
                ApplicationInfo applicationInfo = packageInfo.applicationInfo;
                applicationInfo.sourceDir = apkPath;
                applicationInfo.publicSourceDir = apkPath;
                return readLegacyApiLevel(applicationInfo);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    /**
     * 读取LegacyApiLevel相关内容。
     */
    private static int readLegacyApiLevel(ApplicationInfo applicationInfo) {
        if (applicationInfo.metaData == null) {
            return 0;
        }
        return applicationInfo.metaData.getInt("xposedminversion");
    }

    /**
     * 处理parseInt相关逻辑。
     */
    private static int parseInt(String value) {
        if (TextUtils.isEmpty(value)) {
            return 0;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * 负责ModuleApiInfo相关逻辑。
     */
    private static final class ModuleApiInfo {
        private final List<Integer> apiLevels = new ArrayList<>();
        private boolean modernModule;
        private boolean legacyModule;
        private int legacyApiLevel;
        private int modernMinApiLevel;
        private int modernTargetApiLevel;

        /**
         * 处理buildAvailableApiLevels相关逻辑。
         */
        private void buildAvailableApiLevels() {
            LinkedHashSet<Integer> apiVersions = new LinkedHashSet<>();
            if (legacyApiLevel > 0) {
                apiVersions.add(legacyApiLevel);
            } else if (legacyModule) {
                apiVersions.add(89);
            }

            int minApiVersion = modernMinApiLevel;
            int targetApiVersion = modernTargetApiLevel;
            if (targetApiVersion > 0 && (minApiVersion < 100 || minApiVersion > targetApiVersion)) {
                minApiVersion = targetApiVersion;
            }

            if (targetApiVersion >= 100) {
                for (int apiVersion = minApiVersion; apiVersion <= targetApiVersion; apiVersion++) {
                    apiVersions.add(apiVersion);
                }
            } else if (minApiVersion >= 100) {
                apiVersions.add(minApiVersion);
            } else if (modernModule) {
                apiVersions.add(100);
            }

            apiLevels.clear();
            apiLevels.addAll(apiVersions);
        }
    }

    /**
     * 负责WrapperLoadPlan相关逻辑。
     */
    private static final class WrapperLoadPlan {
        private final String[] wrapperNames;

        /**
         * 初始化WrapperLoadPlan实例。
         */
        private WrapperLoadPlan(String[] wrapperNames) {
            this.wrapperNames = wrapperNames;
        }
    }
}

package fpa;

import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import dalvik.system.InMemoryDexClassLoader;

/**
 * AppStubLoader 加载器，负责资源或模块装载逻辑。
 */
public class AppStubLoader {
    private static ApplicationInfo appInfo;
    /**
     * 处理load相关逻辑。
     */
    public static void load() {
        try {
            getSelfApplicationInfo();

            Log.d("FPA", "Load from " + appInfo.sourceDir);
            ZipFile zf = new ZipFile(appInfo.sourceDir);
            ZipEntry ze = zf.getEntry("fpa/core.dex");
            byte[] dex = readAllBytes(zf.getInputStream(ze));
            zf.close();

            ClassLoader core_loader = loadDexInMemory(dex);
            Method core_init = core_loader.loadClass("fpa.core.CoreEntry").getMethod("loadAppInPack", ClassLoader.class, ApplicationInfo.class);
            core_init.invoke(null, AppEntry.class.getClassLoader(), appInfo);
        }catch (Throwable t){
            throw new ExceptionInInitializerError("FPA初始化失败!!!\n" + t);
        }
    }

    /**
     * 查找ObjectField相关内容。
     */
    private static Field findObjectField(Class<?> clz, String name){
        List<Field> fields = HiddenApiBypass.getInstanceFields(clz);
        for (Field field : fields) {
            if (field.getName().equals(name)) {
                return field;
            }
        }
        return null;
    }
    /**
     * 获取SelfApplicationInfo相关信息。
     */
    private static void getSelfApplicationInfo() {
        try {
            Class<?> activityThreadClz = Class.forName("android.app.ActivityThread");
            Object activityThread = HiddenApiBypass.getDeclaredMethod(activityThreadClz,"currentActivityThread").invoke(null);

            Field mBoundApplicationField = findObjectField(activityThreadClz, "mBoundApplication");
            mBoundApplicationField.setAccessible(true);
            Object mBoundApplication = mBoundApplicationField.get(activityThread);

            Field infoField = findObjectField(mBoundApplication.getClass(), "appInfo");
            infoField.setAccessible(true);
            appInfo = (ApplicationInfo) infoField.get(mBoundApplication);

        }catch (Exception e){
            throw new ExceptionInInitializerError("FPA初始化失败!!!\n" + e);
        }

    }
    /**
     * 加载DexInMemory相关内容。
     */
    private static ClassLoader loadDexInMemory(byte[] dex){
        ByteBuffer[] dexes = new ByteBuffer[]{ByteBuffer.wrap(dex)};
        return new InMemoryDexClassLoader(dexes, null, ClassLoader.getSystemClassLoader());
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
}

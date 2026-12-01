package fpa.hook;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.Signature;

import java.util.List;

import fpa.core.module.RemoteModule;

/**
 * 运行时环境容器，用于保存 Hook 核心与模块加载流程共享的进程级状态。
 */
public class AppEnv {
    public static String packageName;
    public static String processName;

    public static ApplicationInfo baseApp;
    public static String selfApk;
    public static String source_apk_path;
    public static String o_apk_path;

    public static ClassLoader appClassLoader;

    public static Context appContext;

    public static Signature[] signatures;
    public static int sign_bypass_type;
    public static ClassLoader hook_core_cl;

    public static List<RemoteModule> modules; // <packageName, apkPath>
    public static int core_ver = 1;
    public static boolean dynamicMode;
    public static boolean fp;
    public static long read_version_code = -1;
    public static String buildNonce;

    /**
     * 判断当前进程是否为目标应用主进程。
     */
    public static boolean isInMainProc(){
        return processName.equals(packageName);
    }

}

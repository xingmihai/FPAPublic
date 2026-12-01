package fpa.core.signbypass;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Parcel;
import android.os.Parcelable;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipFile;

import fpa.core.reflect.XClass;
import fpa.hook.AppEnv;
import fpa.core.reflect.XField;
import fpa.core.reflect.XMethod;
import fpa.hook.FPAHook;
import fpa.utils.DataUtils;

/**
 * 负责PMSignBypass相关逻辑。
 */
public class PMSignBypass {
    /**
     * 处理enableSignBypassByHook相关逻辑。
     */
    public static void enableSignBypassByHook() throws Exception {
        try {
            FPAHook.doHook(XClass.getInit(PackageInfo.class, Parcel.class), 0, new FPAHook.FPACallback() {
                /**
                 * 处理onHook相关回调。
                 */
                @Override
                public void onHook(FPAHook.FPAParam param) throws Throwable {
                    param.proceed();
                    PackageInfo packageInfo = (PackageInfo) param.this0;
                    replaceSignature(packageInfo);
                    if (packageInfo.packageName.equals(AppEnv.packageName) && AppEnv.read_version_code > 0){
                        packageInfo.setLongVersionCode(AppEnv.read_version_code);
                    }
                }
            });
            hookHasSigningCertificate();
        }catch (Exception e){
            FPAHook.log0("FPASignBypass", "signBypassByHooker fail: " + Log.getStackTraceString(e));
            enableSignBypass();
        }

    }
    /**
     * 处理enableSignBypass相关逻辑。
     */
    public static void enableSignBypass() throws Exception {
        Parcelable.Creator<PackageInfo> originalCreator = PackageInfo.CREATOR;
        Parcelable.Creator<PackageInfo> proxiedCreator = new Parcelable.Creator<>() {
            /**
             * 创建FromParcel相关内容。
             */
            @Override
            public PackageInfo createFromParcel(Parcel source) {
                PackageInfo packageInfo = originalCreator.createFromParcel(source);
                replaceSignature(packageInfo);
                if (packageInfo.packageName.equals(AppEnv.packageName) && AppEnv.read_version_code > 0){
                    packageInfo.setLongVersionCode(AppEnv.read_version_code);
                }
                return packageInfo;
            }

            /**
             * 处理newArray相关逻辑。
             */
            @Override
            public PackageInfo[] newArray(int size) {
                return originalCreator.newArray(size);
            }
        };
        XField.clz(PackageInfo.class).name("CREATOR").set(proxiedCreator);
        try {
            XMethod.obj(XField.clz(PackageManager.class).name("sPackageInfoCache").get()).name("clear").invoke();
        }catch (Throwable ignored){ }
        try {
            Map<?, ?> mCreators = XField.clz(Parcel.class).name("mCreators").get();
            mCreators.clear();
        } catch (Throwable e) {
            FPAHook.log0("FPASignBypass", "fail to clear Parcel.mCreators" + Log.getStackTraceString(e));
        }
        try {
            Map<?, ?> sPairedCreators = XField.clz(Parcel.class).name("sPairedCreators").get();
            sPairedCreators.clear();
        } catch (Throwable e) {
            FPAHook.log0("FPASignBypass", "fail to clear Parcel.sPairedCreators" + Log.getStackTraceString(e));
        }


        FPAHook.doHook(XMethod.clz("android.content.pm.PackageParser").ignoreParam().name("generatePackageInfo").get(), 0, new FPAHook.FPACallback() {
            /**
             * 处理onHook相关回调。
             */
            @Override
            public void onHook(FPAHook.FPAParam param) throws Throwable {
                param.proceed();
                var packageInfo = (PackageInfo) param.getResult();
                if (packageInfo == null)return;
                replaceSignature(packageInfo);
            }
        });
        hookHasSigningCertificate();
    }

    /**
     * 处理PackageManager.hasSigningCertificate相关逻辑。
     */
    private static void hookHasSigningCertificate() {
        hookHasSigningCertificate(PackageManager.class);
        try {
            hookHasSigningCertificate(XClass.loadEx("android.app.ApplicationPackageManager"));
        } catch (Throwable e) {
            FPAHook.log0("FPASignBypass", "skip ApplicationPackageManager.hasSigningCertificate hook: " + e);
        }
    }

    /**
     * 处理PackageManager.hasSigningCertificate相关逻辑。
     */
    private static void hookHasSigningCertificate(Class<?> clazz) {
        try {
            Method method = XMethod.clz(clazz)
                    .name("hasSigningCertificate")
                    .param(String.class, byte[].class, int.class)
                    .ret(boolean.class)
                    .get();
            FPAHook.doHook(method, 0, new FPAHook.FPACallback() {
                /**
                 * 处理onHook相关回调。
                 */
                @Override
                public void onHook(FPAHook.FPAParam param) throws Throwable {
                    if (isExpectedSigningCertificateQuery(param.args)) {
                        param.setResult(true);
                        return;
                    }
                    param.proceed();
                }
            });
        } catch (Throwable e) {
            FPAHook.log0("FPASignBypass", "hook hasSigningCertificate fail in " + clazz + ": " + Log.getStackTraceString(e));
        }
    }

    /**
     * 判断hasSigningCertificate参数是否命中当前应用预期证书。
     */
    private static boolean isExpectedSigningCertificateQuery(Object[] args) {
        if (args == null || args.length < 3) {
            return false;
        }
        if (!AppEnv.packageName.equals(args[0])) {
            return false;
        }
        if (!(args[1] instanceof byte[]) || !(args[2] instanceof Integer)) {
            return false;
        }
        if ((Integer) args[2] != PackageManager.CERT_INPUT_SHA256) {
            return false;
        }
        return hasSignatureSha256((byte[]) args[1]);
    }

    /**
     * 判断是否存在对应SHA-256证书。
     */
    private static boolean hasSignatureSha256(byte[] expectedSha256) {
        if (expectedSha256 == null || AppEnv.signatures == null) {
            return false;
        }
        for (Signature signature : AppEnv.signatures) {
            byte[] digest = sha256(signature.toByteArray());
            if (Arrays.equals(expectedSha256, digest)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 计算SHA-256。
     */
    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 处理native Binder getPackageInfo返回数据。
     */
    public static byte[] patchPackageInfoReply(byte[] replyBytes) {
        if (replyBytes == null || replyBytes.length < 8) {
            return null;
        }
        Parcel in = Parcel.obtain();
        Parcel out = Parcel.obtain();
        try {
            in.unmarshall(replyBytes, 0, replyBytes.length);
            in.setDataPosition(0);

            int exceptionCode = in.readInt();
            if (exceptionCode != 0) {
                return null;
            }
            int present = in.readInt();
            if (present == 0) {
                return null;
            }

            PackageInfo packageInfo = PackageInfo.CREATOR.createFromParcel(in);
            if (packageInfo == null || !AppEnv.packageName.equals(packageInfo.packageName)) {
                return null;
            }
            replaceSignature(packageInfo);
            if (AppEnv.read_version_code > 0) {
                packageInfo.setLongVersionCode(AppEnv.read_version_code);
            }

            out.writeInt(0);
            out.writeInt(1);
            packageInfo.writeToParcel(out, Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
            return out.marshall();
        } catch (Throwable e) {
            FPAHook.log0("FPASignBypass", "patchPackageInfoReply fail: " + Log.getStackTraceString(e));
            return null;
        } finally {
            in.recycle();
            out.recycle();
        }
    }

    /**
     * 处理replaceSignature相关逻辑。
     */
    private static void replaceSignature(PackageInfo packageInfo) {

        if (packageInfo.packageName.equals(AppEnv.packageName)) {
            if (packageInfo.signatures != null && packageInfo.signatures.length > 0) {
                packageInfo.signatures = cloneSignatures(AppEnv.signatures);
            }
            if (packageInfo.signingInfo != null) {
                Signature[] signaturesArray = packageInfo.signingInfo.getApkContentsSigners();
                if (signaturesArray != null && signaturesArray.length > 0) {
                    signaturesArray[0] = AppEnv.signatures[0];
                }
            }
        }else {
            checkAndFillTargetAppSign(packageInfo);
        }
    }

    /**
     * 处理checkAndFillTargetAppSign相关逻辑。
     */
    private static void checkAndFillTargetAppSign(PackageInfo packageInfo){
        if (packageInfo.signatures != null){
            try {
                ZipFile zf = new ZipFile(packageInfo.applicationInfo.sourceDir);
                var ze = zf.getEntry("fpa/config.json");
                if (ze != null){
                    var in = zf.getInputStream(ze);
                    String s = new String(DataUtils.readAllBytes(in));
                    JSONObject json = new JSONObject(s);
                    String sign = json.getString("sign");
                    JSONArray signsArr = new JSONArray(sign);
                    Signature[] signs = new Signature[signsArr.length()];
                    for (int i = 0; i < signsArr.length(); i++) {
                        signs[i] = new Signature(DataUtils.hexToByteArray(signsArr.getString(i)));
                    }
                    packageInfo.signatures = cloneSignatures(signs);
                }
                zf.close();
            }catch (Exception e){
            FPAHook.log0("FPASignFill", Log.getStackTraceString(e));
            }

        }
    }

    /**
     * 处理cloneSignatures相关逻辑。
     */
    private static Signature[] cloneSignatures(Signature[] signatures) {
        if (signatures == null) {
            return null;
        }
        Signature[] result = new Signature[signatures.length];
        for (int i = 0; i < signatures.length; i++) {
            result[i] = new Signature(signatures[i].toByteArray());
        }
        return result;
    }
}

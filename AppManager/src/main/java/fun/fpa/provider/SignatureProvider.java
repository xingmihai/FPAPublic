package fun.fpa.provider;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import fun.fpa.patcher.AppPatchHandler;
import fun.fpa.FPAApp;
import fun.fpa.patcher.SignConfig;
import fun.fpa.utils.FileUtils;

/**
 * SignatureProvider 提供器，负责封装数据访问或能力分发逻辑。
 */
public class SignatureProvider {
    /**
     * 获取Signatures相关信息。
     */
    public static List<SignConfig> getSignatures() {
        List<SignConfig> signatures = new ArrayList<>();

        String localConfigPath = FPAApp.appContext.getFilesDir() + "/custom_jks/config.json";
        try {
            JSONObject json = new JSONObject(FileUtils.readString(localConfigPath));
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject item = json.getJSONObject(key);
                SignConfig config = new SignConfig();
                config.path = item.getString("path");
                config.name = item.getString("name");
                config.key = item.getString("key");
                config.alias = item.getString("alias");
                config.aliasKey = item.getString("aliaskey");
                config.p_custom_id = key;
                signatures.add(config);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return signatures;
    }
    /**
     * 移除CustomSignature相关内容。
     */
    public static void removeCustomSignature(String p_custom_id) {
        try {
            String localConfigPath = FPAApp.appContext.getFilesDir() + "/custom_jks/config.json";
            JSONObject json = new JSONObject(FileUtils.readString(localConfigPath));
            json.remove(p_custom_id);
            FileUtils.write(localConfigPath, json.toString());
        }catch (Exception e){

        }

    }
    /**
     * 更新CustomSignature相关状态。
     */
    public static void updateCustomSignature(SignConfig config) throws Exception {
        String localConfigPath = FPAApp.appContext.getFilesDir() + "/custom_jks/config.json";
        JSONObject json = new JSONObject(FileUtils.readString(localConfigPath));
        JSONObject item = json.getJSONObject(config.p_custom_id);
        item.put("name", config.name);
        item.put("key", config.key);
        item.put("alias", config.alias);
        item.put("aliaskey", config.aliasKey);
        json.put(config.p_custom_id, item);
        FileUtils.write(localConfigPath, json.toString());
    }

    /**
     * 处理addNewCustomSignature相关逻辑。
     */
    public static void addNewCustomSignature(SignConfig config, byte[] jks) throws Exception {
        String custom_p_id = String.valueOf(Math.random());
        String localPath = FPAApp.appContext.getFilesDir() + "/custom_jks/" + custom_p_id;
        FileUtils.write(localPath, jks);

        config.path = localPath;

        String localConfigPath = FPAApp.appContext.getFilesDir() + "/custom_jks/config.json";
        JSONObject json;
        try {
            json = new JSONObject(FileUtils.readString(localConfigPath));
        }catch (Exception e){
            json = new JSONObject();
        }

        JSONObject new_item = new JSONObject();
        new_item.put("path", config.path);
        new_item.put("name", config.name);
        new_item.put("key", config.key);
        new_item.put("alias", config.alias);
        new_item.put("aliaskey", config.aliasKey);
        json.put(custom_p_id, new_item);

        FileUtils.write(localConfigPath, json.toString());
    }
}

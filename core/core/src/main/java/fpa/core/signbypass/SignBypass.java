package fpa.core.signbypass;

import fpa.hook.AppEnv;

/**
 * 负责签名绕过等级的归一化与分发。
 */
public class SignBypass {
    /**
     * 归一化签名绕过等级，兼容旧配置中的非法等级值。
     */
    public static int normalizeType(int bypassSignType) {
        return switch (bypassSignType) {
            case 0, 1, 2, 3 -> bypassSignType;
            default -> 1;
        };
    }

    /**
     * 按当前配置启用对应等级的签名绕过。
     */
    public static void enable() throws Exception {
        SignBypassLevel bypassLevel = switch (AppEnv.sign_bypass_type) {
            case 1 -> new LevelOneSignBypass();
            case 2 -> new LevelTwoSignBypass();
            case 3 -> new MixSignBypass();
            default -> null;
        };
        if (bypassLevel != null) {
            bypassLevel.enable();
        }
    }
}

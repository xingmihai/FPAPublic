package fun.fpa.patcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import fun.fpa.MainActivity;
import fun.fpa.R;
import fun.fpa.databinding.ActivityAppPatchConfigBinding;
import fun.fpa.databinding.AppPatchConfigRootBinding;
import fun.fpa.provider.SignatureProvider;
import fun.fpa.utils.ConfigUtils;
import fun.fpa.utils.DataUtils;
import fun.fpa.utils.SystemFileSelector;

/**
 * AppPatchConfigActivity 页面，负责界面展示与交互逻辑。
 */
public class AppPatchConfigActivity extends AppCompatActivity {
    private static final String EXTRA_SOURCE_APK_PATH = "source_apk_path";
    private static final String EXTRA_SPLIT_APK_PATHS = "split_apk_paths";
    private static final String EXTRA_HOOK_CORE = "hook_core";
    private static final String EXTRA_BYPASS_SIGN_TYPE = "bypass_sign_type";
    private static final String EXTRA_INJECT_FILE_PROVIDER = "inject_file_provider";
    private static final String EXTRA_USE_DYNAMIC_LOADER = "use_dynamic_loader";
    private static final String EXTRA_EXTRA_APP_APK_PATH = "extra_app_apk_path";

    private ActivityAppPatchConfigBinding binding;
    private AppPatchConfigRootBinding contentBinding;
    private PatchConfig patchConfig;
    private List<SignConfig> signConfigs;
    private AtomicInteger selectedSignatureIndex;
    private PackageInfo packageInfo;
    private ApplicationInfo applicationInfo;

    /**
     * 创建Intent相关内容。
     */
    public static Intent createIntent(Context context, PatchConfig config) {
        Intent intent = new Intent(context, AppPatchConfigActivity.class);
        intent.putExtra(EXTRA_SOURCE_APK_PATH, config.sourceApkPath);
        if (config.splitApkPaths != null) {
            intent.putStringArrayListExtra(EXTRA_SPLIT_APK_PATHS, new ArrayList<>(config.splitApkPaths));
        }
        intent.putExtra(EXTRA_HOOK_CORE, PatchConfig.normalizeHookCore(config.hook_core));
        intent.putExtra(EXTRA_BYPASS_SIGN_TYPE, PatchConfig.normalizeBypassSignType(config.bypass_sign_type));
        intent.putExtra(EXTRA_INJECT_FILE_PROVIDER, config.inject_file_provider);
        intent.putExtra(EXTRA_USE_DYNAMIC_LOADER, config.useDynamicLoader);
        intent.putExtra(EXTRA_EXTRA_APP_APK_PATH, config.extra_app_apk_path);
        return intent;
    }

    /**
     * 处理onCreate相关回调。
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAppPatchConfigBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        contentBinding = AppPatchConfigRootBinding.inflate(getLayoutInflater(), binding.configContainer, true);
        patchConfig = readPatchConfig();
        if (TextUtils.isEmpty(patchConfig.sourceApkPath)) {
            Toast.makeText(this, R.string.patch_config_missing, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        packageInfo = getPackageManager().getPackageArchiveInfo(patchConfig.sourceApkPath, 0);
        if (packageInfo == null || packageInfo.applicationInfo == null) {
            Toast.makeText(this, R.string.patch_parse_apk_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        applicationInfo = packageInfo.applicationInfo;
        applicationInfo.sourceDir = patchConfig.sourceApkPath;
        applicationInfo.publicSourceDir = patchConfig.sourceApkPath;

        signConfigs = SignatureProvider.getSignatures();
        if (signConfigs.isEmpty()) {
            Toast.makeText(this, R.string.patch_config_missing, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        int savedSignatureIndex = ConfigUtils.readInt("useSignConfig", 0);
        selectedSignatureIndex = new AtomicInteger(Math.max(0, Math.min(savedSignatureIndex, signConfigs.size() - 1)));

        bindHeader();
        bindContent();
        bindActions();
    }

    /**
     * 读取PatchConfig相关内容。
     */
    private PatchConfig readPatchConfig() {
        Intent intent = getIntent();
        PatchConfig config = new PatchConfig();
        config.sourceApkPath = intent.getStringExtra(EXTRA_SOURCE_APK_PATH);
        config.splitApkPaths = intent.getStringArrayListExtra(EXTRA_SPLIT_APK_PATHS);
        config.hook_core = PatchConfig.normalizeHookCore(intent.getIntExtra(EXTRA_HOOK_CORE, PatchConfig.HOOK_CORE_LSPLANT));
        config.bypass_sign_type = PatchConfig.normalizeBypassSignType(intent.getIntExtra(EXTRA_BYPASS_SIGN_TYPE, 1));
        config.inject_file_provider = intent.getBooleanExtra(EXTRA_INJECT_FILE_PROVIDER, false);
        config.useDynamicLoader = intent.getBooleanExtra(EXTRA_USE_DYNAMIC_LOADER, false);
        config.extra_app_apk_path = intent.getStringExtra(EXTRA_EXTRA_APP_APK_PATH);
        return config;
    }

    /**
     * 绑定Header相关对象或状态。
     */
    private void bindHeader() {
        CharSequence appLabel = applicationInfo.loadLabel(getPackageManager());
        binding.tvPageTitle.setText(appLabel);
        binding.tvPageSubtitle.setText(getString(R.string.patch_config_page_subtitle_format, applicationInfo.packageName));
    }

    /**
     * 绑定Content相关对象或状态。
     */
    private void bindContent() {
        contentBinding.tvAppName.setText(applicationInfo.loadLabel(getPackageManager()));
        contentBinding.rbCoreLsplant.setChecked(patchConfig.hook_core == PatchConfig.HOOK_CORE_LSPLANT);
        contentBinding.rbCorePine.setChecked(patchConfig.hook_core == PatchConfig.HOOK_CORE_PINE);
        contentBinding.rbCoreLsplantNoinline.setChecked(patchConfig.hook_core == PatchConfig.HOOK_CORE_LSPLANT_NOINLINE);
        contentBinding.rbBypassDisable.setChecked(patchConfig.bypass_sign_type == PatchConfig.BYPASS_SIGN_DISABLE);
        contentBinding.rbBypassSeccomp.setChecked(patchConfig.bypass_sign_type == PatchConfig.BYPASS_SIGN_SECCOMP);
        contentBinding.rbBypassHook.setChecked(patchConfig.bypass_sign_type == PatchConfig.BYPASS_SIGN_HOOK);
        contentBinding.rbBypassMix.setChecked(patchConfig.bypass_sign_type == PatchConfig.BYPASS_SIGN_MIX);
        contentBinding.cbExtraInjectFileProvider.setChecked(patchConfig.inject_file_provider);
        contentBinding.cbExtraDynamicLoad.setChecked(patchConfig.useDynamicLoader);
        contentBinding.edExtraChangeVersionCode.setText(String.valueOf(packageInfo.getLongVersionCode()));
        updateSignatureText();
        updateExtraSignText();
    }

    /**
     * 绑定Actions相关对象或状态。
     */
    private void bindActions() {
        contentBinding.tvApkSign.setOnClickListener(v -> showSignaturePicker());
        contentBinding.btnExtraSign.setOnClickListener(v -> showPrebuiltApkActions());
        binding.btnStartPatch.setOnClickListener(v -> startPatch());
    }

    /**
     * 显示SignaturePicker相关内容。
     */
    private void showSignaturePicker() {
        ArrayList<String> signTitles = new ArrayList<>();
        for (SignConfig sign : signConfigs) {
            signTitles.add(sign.name);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.patch_select_signature_title)
                .setItems(signTitles.toArray(new String[0]), (dialog, which) -> {
                    selectedSignatureIndex.set(which);
                    ConfigUtils.writeInt("useSignConfig", which);
                    updateSignatureText();
                })
                .show();
    }

    /**
     * 显示PrebuiltApkActions相关内容。
     */
    private void showPrebuiltApkActions() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.patch_prebuilt_apk_action_title)
                .setItems(R.array.patch_prebuilt_apk_actions, (dialog, which) -> {
                    if (which == 0) {
                        SystemFileSelector.selectFiles(getString(R.string.patch_select_apk_for_signature), "application/vnd.android.package-archive", files -> {
                            String cachePath = getCacheDir().getAbsolutePath() + "/sign_temp.apk";
                            try (InputStream is = getContentResolver().openInputStream(files.getUri());
                                 OutputStream os = new FileOutputStream(cachePath)) {
                                if (is == null) {
                                    throw new IllegalStateException("prebuilt apk stream is null");
                                }
                                DataUtils.copyStream(is, os);
                                patchConfig.extra_app_apk_path = cachePath;
                                updateExtraSignText();
                            } catch (Exception e) {
                                Toast.makeText(this, getString(R.string.patch_fetch_prebuilt_signature_failed_format, e), Toast.LENGTH_LONG).show();
                            }
                        });
                    } else {
                        patchConfig.extra_app_apk_path = null;
                        updateExtraSignText();
                    }
                })
                .setPositiveButton(R.string.dialog_ok, null)
                .show();
    }

    /**
     * 更新SignatureText相关状态。
     */
    private void updateSignatureText() {
        contentBinding.tvApkSign.setText(getString(
                R.string.patch_repackage_signature_format,
                signConfigs.get(selectedSignatureIndex.get()).name));
    }

    /**
     * 更新ExtraSignText相关状态。
     */
    private void updateExtraSignText() {
        int statusRes = TextUtils.isEmpty(patchConfig.extra_app_apk_path)
                ? R.string.patch_status_unused
                : R.string.patch_status_used;
        contentBinding.btnExtraSign.setText(getString(
                R.string.patch_prebuilt_official_apk_format,
                getString(statusRes)));
    }

    /**
     * 启动Patch相关流程。
     */
    private void startPatch() {
        contentBinding.tilExtraChangeVersionCode.setError(null);
        CharSequence versionCodeText = contentBinding.edExtraChangeVersionCode.getText();
        if (versionCodeText == null) {
            contentBinding.tilExtraChangeVersionCode.setError(getString(R.string.patch_invalid_version_code));
            Toast.makeText(this, R.string.patch_invalid_version_code, Toast.LENGTH_SHORT).show();
            return;
        }

        String versionCodeValue = versionCodeText.toString().trim();
        if (versionCodeValue.isEmpty()) {
            contentBinding.tilExtraChangeVersionCode.setError(getString(R.string.patch_invalid_version_code));
            Toast.makeText(this, R.string.patch_invalid_version_code, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            patchConfig.targetApkPath = getCacheDir() + "/" + applicationInfo.packageName + ".apk";
            patchConfig.signaturePath = signConfigs.get(selectedSignatureIndex.get());
            patchConfig.inject_file_provider = contentBinding.cbExtraInjectFileProvider.isChecked();
            patchConfig.useDynamicLoader = contentBinding.cbExtraDynamicLoad.isChecked();
            patchConfig.real_version_code = packageInfo.getLongVersionCode();
            patchConfig.patch_version_code = Long.parseLong(versionCodeValue);

            if (contentBinding.rbCoreLsplant.isChecked()) {
                patchConfig.hook_core = PatchConfig.HOOK_CORE_LSPLANT;
            } else if (contentBinding.rbCorePine.isChecked()) {
                patchConfig.hook_core = PatchConfig.HOOK_CORE_PINE;
            } else if (contentBinding.rbCoreLsplantNoinline.isChecked()) {
                patchConfig.hook_core = PatchConfig.HOOK_CORE_LSPLANT_NOINLINE;
            }

            if (contentBinding.rbBypassDisable.isChecked()) {
                patchConfig.bypass_sign_type = PatchConfig.BYPASS_SIGN_DISABLE;
            } else if (contentBinding.rbBypassSeccomp.isChecked()) {
                patchConfig.bypass_sign_type = PatchConfig.BYPASS_SIGN_SECCOMP;
            } else if (contentBinding.rbBypassHook.isChecked()) {
                patchConfig.bypass_sign_type = PatchConfig.BYPASS_SIGN_HOOK;
            } else if (contentBinding.rbBypassMix.isChecked()) {
                patchConfig.bypass_sign_type = PatchConfig.BYPASS_SIGN_MIX;
            }

            AppPatchDialog.startPatch(this, patchConfig, patchSucceeded -> {
                if (!patchSucceeded) {
                    return;
                }
                setResult(RESULT_OK);
                MainActivity.callOnAppListChanged();
                finish();
            });
        } catch (NumberFormatException e) {
            contentBinding.tilExtraChangeVersionCode.setError(getString(R.string.patch_invalid_version_code));
            Toast.makeText(this, R.string.patch_invalid_version_code, Toast.LENGTH_SHORT).show();
        }
    }
}




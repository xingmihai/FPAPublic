package fun.fpa.repo;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import fun.fpa.R;
import fun.fpa.databinding.ModuleRepoAppItemBinding;
import fun.fpa.databinding.ModuleRepoItemBinding;
import fun.fpa.databinding.ModuleRepoRootBinding;
import fun.fpa.provider.IAppInfoProvider;
import fun.fpa.utils.HttpUtils;
import fun.fpa.utils.async.Async;

/**
 * 负责RepoAct相关逻辑。
 */
public class RepoAct extends AppCompatActivity {
    private static final int SORT_DEFAULT = 0;
    private static final int SORT_UPDATE_TIME = 1;
    private final List<RepoData.ModuleInfo> modules = new ArrayList<>();
    private final List<RepoData.ModuleInfo> mirror_modules = new ArrayList<>();
    private ModuleRepoRootBinding binding;
    private MAdapter mAdapter;
    private boolean advancedExpanded = false;
    private int currentSortMode = SORT_DEFAULT;
    private String searchKeyword = "";
    private String scopeFilterPackage = null;
    /**
     * 处理onCreate相关回调。
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ModuleRepoRootBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAdapter = new MAdapter();
        binding.content.setLayoutManager(new LinearLayoutManager(this));
        binding.content.setAdapter(mAdapter);
        binding.advancedPanel.setVisibility(View.GONE);
        updateAdvancedToggle(false);
        updateScopeFilterButton();

        Async.runLoading(this, operator -> {
            operator.setText(getString(R.string.repo_loading_repo));
            modules.clear();
            refreshRepo();

            Async.runOnUi(this::applyFilters);
        });

        binding.btnToggleAdvanced.setOnClickListener(v -> toggleAdvancedPanel());

        binding.edSearchBox.addTextChangedListener(new TextWatcher() {
            /**
             * 处理beforeTextChanged相关逻辑。
             */
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            /**
             * 处理onTextChanged相关回调。
             */
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchKeyword = s.toString().trim().toLowerCase();
                applyFilters();
            }

            /**
             * 处理afterTextChanged相关逻辑。
             */
            @Override
            public void afterTextChanged(Editable s) {

            }
        });

        binding.btnSortDefault.setOnClickListener(v -> {
            if (binding.btnSortDefault.isChecked()){
                currentSortMode = SORT_DEFAULT;
                applyFilters();
            }
        });

        binding.btnSortUpdateTime.setOnClickListener(v ->{
            if (binding.btnSortUpdateTime.isChecked()){
                currentSortMode = SORT_UPDATE_TIME;
                applyFilters();
            }
        });

        binding.btnSearchFilterScope.setOnClickListener(v -> showScopeFilterDialog());
    }

    /**
     * 处理toggleAdvancedPanel相关逻辑。
     */
    private void toggleAdvancedPanel() {
        advancedExpanded = !advancedExpanded;
        AutoTransition transition = new AutoTransition();
        transition.setDuration(180);
        TransitionManager.beginDelayedTransition(binding.headerContent, transition);
        binding.advancedPanel.setVisibility(advancedExpanded ? View.VISIBLE : View.GONE);
        updateAdvancedToggle(advancedExpanded);
    }

    /**
     * 更新AdvancedToggle相关状态。
     */
    private void updateAdvancedToggle(boolean expanded) {
        binding.btnToggleAdvanced.setText(expanded ? R.string.repo_hide_actions : R.string.repo_more_actions);
    }

    /**
     * 更新ScopeFilterButton相关状态。
     */
    private void updateScopeFilterButton() {
        if (scopeFilterPackage == null || scopeFilterPackage.isEmpty()) {
            binding.btnSearchFilterScope.setText(R.string.repo_filter_scope);
        } else {
            binding.btnSearchFilterScope.setText(getString(R.string.repo_filter_scope_selected, scopeFilterPackage));
        }
    }

    /**
     * 处理applyFilters相关逻辑。
     */
    private void applyFilters() {
        mirror_modules.clear();
        for (RepoData.ModuleInfo info : modules) {
            if (!searchKeyword.isEmpty()) {
                boolean searchMatched = info.pkg.toLowerCase().contains(searchKeyword)
                        || info.desc.toLowerCase().contains(searchKeyword)
                        || info.summary.toLowerCase().contains(searchKeyword)
                        || info.author.toLowerCase().contains(searchKeyword);
                if (!searchMatched) {
                    continue;
                }
            }

            if (scopeFilterPackage != null && !scopeFilterPackage.isEmpty()
                    && !info.full_avail_apps.contains(scopeFilterPackage)) {
                continue;
            }
            mirror_modules.add(info);
        }

        if (currentSortMode == SORT_UPDATE_TIME) {
            mirror_modules.sort((o1, o2) -> -Long.compare(o1.new_version_time, o2.new_version_time));
        } else {
            mirror_modules.sort((o1, o2) -> -Long.compare(o1.new_version_time, o2.new_version_time));
            mirror_modules.sort((o1, o2) -> Integer.compare(o2.avail_apps.size(), o1.avail_apps.size()));
        }
        updateScopeFilterButton();
        mAdapter.notifyDataSetChanged();
    }

    /**
     * 显示ScopeFilterDialog相关内容。
     */
    private void showScopeFilterDialog() {
        Async.runLoading(this, operator -> {
            operator.setText(getString(R.string.repo_loading));
            var pm = IAppInfoProvider.checkAndGetProvider(this);
            List<IAppInfoProvider.AppInfo> pkgs = pm.queryAllAppInfo();
            HashMap<String, RepoData.LocalRepoAppData> tmpMaps = new HashMap<>();
            for (var pkg : pkgs){
                for (var info : modules){
                    if (info.full_avail_apps.contains(pkg.packageName) && !pkg.isSystemApp){
                        RepoData.LocalRepoAppData data = tmpMaps.get(pkg.packageName);
                        if (data == null) {
                            data = new RepoData.LocalRepoAppData();
                            data.appInfo = pkg;
                            tmpMaps.put(pkg.packageName, data);
                        }
                        data.modules.add(info);
                    }
                }
            }
            Async.runOnUi(() -> {
                ScrollView sv = new ScrollView(this);
                LinearLayout ll = new LinearLayout(RepoAct.this);
                sv.addView(ll);
                ll.setOrientation(LinearLayout.VERTICAL);
                var mDialog = new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.repo_filter_scope_title)
                        .setView(sv)
                        .setNegativeButton(R.string.repo_filter_clear, (dialog, which) -> {
                            scopeFilterPackage = null;
                            applyFilters();
                        })
                        .create();
                for (var item : tmpMaps.values()){
                    if (!item.modules.isEmpty()){
                        ModuleRepoAppItemBinding appItem = ModuleRepoAppItemBinding.inflate(getLayoutInflater());
                        appItem.appitemName.setText(getString(
                                R.string.repo_app_name_with_label_format,
                                item.appInfo.name,
                                getResources().getQuantityString(
                                        R.plurals.repo_available_module_count,
                                        item.modules.size(),
                                        item.modules.size())));
                        appItem.appitemPkgname.setText(item.appInfo.packageName);
                        appItem.appitemVersion.setText(getString(
                                R.string.repo_version_name_code_format,
                                item.appInfo.versionName,
                                String.valueOf(item.appInfo.versionCode)));
                        appItem.appitemIcon.setImageDrawable(pm.getAppIconByPackageName(item.appInfo.packageName));
                        ll.addView(appItem.getRoot());

                        appItem.getRoot().setOnClickListener(v22 -> {
                            scopeFilterPackage = item.appInfo.packageName;
                            applyFilters();
                            mDialog.dismiss();
                        });
                    }
                }
                mDialog.show();
            });
        });
    }

    /**
     * 刷新Repo相关状态。
     */
    private void refreshRepo() throws Exception {
        List<IAppInfoProvider.AppInfo> pkgs = IAppInfoProvider.checkAndGetProvider(this).queryAllAppInfo();
        String url = "https://repo.fpfast.top/repo/modules";
        String data = HttpUtils.getString(url);

        JSONObject json = new JSONObject(data);
        JSONArray mArr = json.getJSONArray("modules");

        for (int i = 0; i < mArr.length(); i++) {
            JSONObject obj = mArr.getJSONObject(i);
            RepoData.ModuleInfo info = new RepoData.ModuleInfo();
            info.pkg = obj.optString("pkg");
            info.author = obj.optString("author");
            info.readme_text = obj.optString("readme_text");
            info.readme_html = obj.optString("readme_html");
            info.summary = obj.optString("summary");
            info.desc = obj.optString("desc");
            info.version_time = obj.optLong("createTime", obj.optLong("create_time", 0));
            info.new_version_time = obj.optLong("new_update_time", 0);
            info.new_version_name = obj.optString("new_version");
            info.new_version_code = obj.optLong("new_version_code", 0);
            info.xplspmax = obj.optInt("xplspmax", 0);
            info.xplegacymax = obj.optInt("xplegacymax", 0);

            JSONArray xp89scope = obj.optJSONArray("xp89scope");
            JSONArray xp100scope = obj.optJSONArray("xp100scope");
            HashSet<String> avail_apps = new HashSet<>();
            if (xp89scope != null) {
                for (int j = 0; j < xp89scope.length(); j++) {
                    avail_apps.add(xp89scope.optString(j));
                }
            }
            if (xp100scope != null) {
                for (int j = 0; j < xp100scope.length(); j++) {
                    avail_apps.add(xp100scope.optString(j));
                }
            }
            for (var online_scope : avail_apps){
                for (var pkg : pkgs){
                    if (online_scope.equals(pkg.packageName)){
                        info.avail_apps.add(pkg.packageName);
                    }
                }
                info.full_avail_apps.add(online_scope);
            }

            modules.add(info);
        }

        modules.sort((o1, o2) -> -Long.compare(o1.new_version_time, o2.new_version_time));
        modules.sort((o1, o2) -> Integer.compare(o2.avail_apps.size(), o1.avail_apps.size()));
    }

    /**
     * MAdapter 适配器，负责列表项绑定与展示逻辑。
     */
    private class MAdapter extends RecyclerView.Adapter {
        private LayoutInflater inflater;
        private static final SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        /**
         * 初始化MAdapter实例。
         */
        public MAdapter() {
            inflater = LayoutInflater.from(RepoAct.this);
        }
        /**
         * 处理onCreateViewHolder相关回调。
         */
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RecyclerView.ViewHolder(inflater.inflate(R.layout.module_repo_item, parent, false)) {
            };
        }

        /**
         * 处理onBindViewHolder相关回调。
         */
        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ModuleRepoItemBinding item = ModuleRepoItemBinding.bind(holder.itemView);
            RepoData.ModuleInfo info = mirror_modules.get(position);
            String moduleName = TextUtils.isEmpty(info.desc) ? info.pkg : info.desc;

            item.tvTitle.setText(buildModuleTitle(moduleName, info));
            item.tvPkg.setText(info.pkg);
            item.tvDesc.setText(info.summary);
            item.tvInfo.setText(getString(
                    R.string.repo_item_latest_info_format,
                    info.new_version_name,
                    sdf.format(info.new_version_time)));

            item.tvUseTip.setTextColor(getColor(R.color.fpa_primary));
            item.tvUseTip.setVisibility(View.VISIBLE);
            item.tvUseTip.setText(getResources().getQuantityString(
                    R.plurals.repo_available_app_count,
                    info.avail_apps.size(),
                    info.avail_apps.size()));
            item.tvUseTip.setOnClickListener(v ->{
                LinearLayout ll = new LinearLayout(RepoAct.this);
                ll.setOrientation(LinearLayout.VERTICAL);
                ScrollView sv = new ScrollView(RepoAct.this);
                sv.addView(ll);
                for (String pkg : info.avail_apps){
                    IAppInfoProvider.AppInfo app = IAppInfoProvider.checkAndGetProvider(RepoAct.this).queryAppInfoByPackageName(pkg);
                    if (app != null){
                        ModuleRepoAppItemBinding appItem = ModuleRepoAppItemBinding.inflate(getLayoutInflater());
                        appItem.appitemName.setText(app.name);
                        appItem.appitemPkgname.setText(app.packageName);
                        appItem.appitemVersion.setText(getString(
                                R.string.repo_version_name_code_format,
                                app.versionName,
                                String.valueOf(app.versionCode)));
                        appItem.appitemIcon.setImageDrawable(IAppInfoProvider.checkAndGetProvider(RepoAct.this).getAppIconByPackageName(app.packageName));
                        ll.addView(appItem.getRoot());
                    }
                }

                for (String pkg : info.full_avail_apps){
                    if (!info.avail_apps.contains(pkg)){
                        ModuleRepoAppItemBinding appItem = ModuleRepoAppItemBinding.inflate(getLayoutInflater());
                        appItem.appitemName.setText(getString(R.string.repo_uninstalled_pkg_format, pkg));
                        appItem.appitemPkgname.setText(pkg);
                        appItem.appitemVersion.setText("");
                        ll.addView(appItem.getRoot());
                    }
                }
                new MaterialAlertDialogBuilder(RepoAct.this)
                        .setTitle(R.string.repo_applicable_apps_title)
                        .setView(sv)
                        .setPositiveButton(R.string.repo_dialog_close, null)
                        .show();
            });

            if (info.full_avail_apps.contains("android") || info.full_avail_apps.contains("system") || info.full_avail_apps.contains("com.android.systemui")){
                item.tvUseTip.setVisibility(View.VISIBLE);
                item.tvUseTip.append("\n" + getString(R.string.repo_fpa_load_warning));
                item.tvUseTip.setTextColor(getColor(R.color.fpa_error));
            }

            item.getRoot().setOnClickListener(v -> {
                RepoItemAct.sModuleCache.clear();
                RepoItemAct.sModuleCache.put(info.pkg, info);
                Intent it = new Intent(RepoAct.this, RepoItemAct.class);
                it.putExtra("pkg", info.pkg);
                startActivity(it);
            });

        }

        /**
         * 获取ItemCount相关信息。
         */
        @Override
        public int getItemCount() {
            return mirror_modules.size();
        }

        /**
         * 处理buildModuleTitle相关逻辑。
         */
        private String buildModuleTitle(String moduleName, RepoData.ModuleInfo info) {
            List<String> apiValues = new ArrayList<>(2);
            if (info.xplspmax > 0) {
                apiValues.add(String.valueOf(info.xplspmax));
            }
            if (info.xplegacymax > 0) {
                apiValues.add(String.valueOf(info.xplegacymax));
            }
            if (apiValues.isEmpty()) {
                return moduleName;
            }
            return moduleName + getString(R.string.repo_module_api_suffix_format, TextUtils.join(",", apiValues));
        }
    }
}

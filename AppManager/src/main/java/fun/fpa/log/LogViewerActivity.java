package fun.fpa.log;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.ArrayList;
import java.util.List;

import fun.fpa.R;
import fun.fpa.databinding.ActivityLogViewerBinding;

/**
 * LogViewerActivity 页面，负责界面展示与交互逻辑。
 */
public class LogViewerActivity extends AppCompatActivity {
    private static final String EXTRA_TARGET_PACKAGE = "target_package";
    private static final String EXTRA_TARGET_LABEL = "target_label";
    private static final int PAGE_SIZE = 80;

    private ActivityLogViewerBinding binding;
    private MaterialToolbar toolbar;
    private TextView tvCurrentSource;
    private TextView tvEmpty;
    private LinearProgressIndicator progressIndicator;
    private RecyclerView recyclerView;

    private LinearLayoutManager layoutManager;
    private LogViewerAdapter adapter;

    private String targetPackageName;
    private String targetLabel;
    private List<LogModels.LogSourceItem> sources = new ArrayList<>();
    private LogModels.LogSourceItem currentSource;
    private LogRepository.PagedLogReader currentReader;
    private boolean loading;
    private boolean reachedStart;
    private int loadGeneration;

    /**
     * 创建Intent相关内容。
     */
    public static Intent createIntent(Context context, String targetPackageName, String targetLabel) {
        Intent intent = new Intent(context, LogViewerActivity.class);
        intent.putExtra(EXTRA_TARGET_PACKAGE, targetPackageName);
        intent.putExtra(EXTRA_TARGET_LABEL, targetLabel);
        return intent;
    }

    /**
     * 处理onCreate相关回调。
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLogViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        targetPackageName = getIntent().getStringExtra(EXTRA_TARGET_PACKAGE);
        targetLabel = getIntent().getStringExtra(EXTRA_TARGET_LABEL);
        if (TextUtils.isEmpty(targetPackageName)) {
            finish();
            return;
        }
        if (TextUtils.isEmpty(targetLabel)) {
            targetLabel = targetPackageName;
        }

        bindViews();
        bindRecyclerView();
        loadSources();
    }

    /**
     * 绑定Views相关对象或状态。
     */
    private void bindViews() {
        toolbar = binding.toolbar;
        tvCurrentSource = binding.tvCurrentSource;
        tvEmpty = binding.tvEmpty;
        progressIndicator = binding.progressIndicator;
        recyclerView = binding.logList;

        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationOnClickListener(v -> finish());
        tvCurrentSource.setOnClickListener(v -> showSourceSelector());
    }

    /**
     * 绑定RecyclerView相关对象或状态。
     */
    private void bindRecyclerView() {
        adapter = new LogViewerAdapter();
        layoutManager = new LinearLayoutManager(this);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setAdapter(adapter);
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            /**
             * 处理onScrolled相关回调。
             */
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy >= 0 || loading || currentReader == null) {
                    return;
                }
                int firstVisible = layoutManager.findFirstVisibleItemPosition();
                if (firstVisible <= 3) {
                    loadOlderEntries();
                }
            }
        });
    }

    /**
     * 加载Sources相关内容。
     */
    private void loadSources() {
        setLoading(true);
        int generation = ++loadGeneration;
        new Thread(() -> {
            List<LogModels.LogSourceItem> loadedSources = LogRepository.loadSources(this, targetPackageName);
            runOnUiThread(() -> {
                if (isFinishing() || generation != loadGeneration) {
                    return;
                }
                sources = loadedSources;
                LogModels.LogSourceItem defaultSource = findSource(LogRepository.FRAMEWORK_SOURCE_ID);
                if (defaultSource == null && !sources.isEmpty()) {
                    defaultSource = sources.get(0);
                }
                switchSource(defaultSource, true);
            });
        }, "log-viewer-sources").start();
    }

    /**
     * 显示SourceSelector相关内容。
     */
    private void showSourceSelector() {
        if (sources.isEmpty()) {
            return;
        }
        CharSequence[] labels = new CharSequence[sources.size()];
        int checkedIndex = -1;
        for (int i = 0; i < sources.size(); i++) {
            labels[i] = sources.get(i).displayName;
            if (currentSource != null && TextUtils.equals(currentSource.id, sources.get(i).id)) {
                checkedIndex = i;
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.log_viewer_select_source_title)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    dialog.dismiss();
                    switchSource(sources.get(which), true);
                })
                .show();
    }

    /**
     * 处理switchSource相关逻辑。
     */
    private void switchSource(@Nullable LogModels.LogSourceItem source, boolean scrollToBottom) {
        currentSource = source;
        currentReader = source == null ? null : LogRepository.openReader(targetPackageName, source.id);
        reachedStart = false;
        adapter.replaceAll(new ArrayList<>());
        tvCurrentSource.setText(getString(R.string.log_viewer_current_source_format,
                source != null ? source.displayName : getString(R.string.log_viewer_framework_label)));
        setLoading(true);
        int generation = ++loadGeneration;
        new Thread(() -> {
            List<LogModels.LogEntryItem> page = currentReader != null ? currentReader.loadPreviousPage(PAGE_SIZE) : new ArrayList<>();
            runOnUiThread(() -> {
                if (isFinishing() || generation != loadGeneration) {
                    return;
                }
                adapter.replaceAll(page);
                reachedStart = currentReader == null || !currentReader.hasMore();
                updateEmptyState(page.isEmpty());
                setLoading(false);
                if (scrollToBottom && !page.isEmpty()) {
                    recyclerView.scrollToPosition(page.size() - 1);
                }
            });
        }, "log-viewer-initial").start();
    }

    /**
     * 加载OlderEntries相关内容。
     */
    private void loadOlderEntries() {
        if (currentReader == null || loading || reachedStart || !currentReader.hasMore()) {
            return;
        }
        loading = true;
        progressIndicator.setVisibility(View.VISIBLE);
        final int firstVisible = layoutManager.findFirstVisibleItemPosition();
        final View firstView = recyclerView.getChildAt(0);
        final int topOffset = firstView != null ? firstView.getTop() : 0;
        int generation = loadGeneration;
        new Thread(() -> {
            List<LogModels.LogEntryItem> page = currentReader.loadPreviousPage(PAGE_SIZE);
            runOnUiThread(() -> {
                if (isFinishing() || generation != loadGeneration) {
                    return;
                }
                if (!page.isEmpty()) {
                    adapter.prepend(page);
                    layoutManager.scrollToPositionWithOffset(firstVisible + page.size(), topOffset);
                } else {
                    reachedStart = true;
                }
                reachedStart = reachedStart || !currentReader.hasMore();
                loading = false;
                progressIndicator.setVisibility(View.GONE);
            });
        }, "log-viewer-more").start();
    }

    /**
     * 更新EmptyState相关状态。
     */
    private void updateEmptyState(boolean empty) {
        tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(empty ? View.INVISIBLE : View.VISIBLE);
    }

    /**
     * 设置Loading相关状态。
     */
    private void setLoading(boolean show) {
        loading = show;
        progressIndicator.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            updateEmptyState(false);
        }
    }

    /**
     * 查找Source相关内容。
     */
    private LogModels.LogSourceItem findSource(String sourceId) {
        for (LogModels.LogSourceItem source : sources) {
            if (TextUtils.equals(source.id, sourceId)) {
                return source;
            }
        }
        return null;
    }
}





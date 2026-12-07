package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.SQLException;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.rank.RankAdapter;
import edu.hitsz.aircraftwar.rank.RankDao;
import edu.hitsz.aircraftwar.rank.RankEntry;
import edu.hitsz.aircraftwar.rank.RankEntryDialog;
import edu.hitsz.aircraftwar.rank.SQLiteRankDao;

import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 本地排行榜页面，支持按简单、普通、困难筛选查看本地 SQLite 成绩，并支持录入、结算保存和删除记录。
 * 所有数据库读写都在进程级单线程队列 {@code DATABASE_QUEUE} 中串行执行，完成后再投递回主线程更新界面。
 */
public final class RankActivity extends Activity {
    private static final String TAG = "AircraftWarRank";
    private static final String DIFFICULTY_KEY = "difficulty";
    private static final String SCORE_KEY = "score";
    private static final String ROUND_KEY = "round_id";
    private static final int NO_PENDING_SCORE = -1;

    // One process-wide queue orders reads and writes even when a ranking screen is recreated.
    private static final ExecutorService DATABASE_QUEUE = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "AircraftWar-RankDB"));

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final EnumMap<Difficulty, Button> filters = new EnumMap<>(Difficulty.class);

    private RankDao dao;
    private RankAdapter adapter;
    private TextView status;
    private Button addButton;
    private Difficulty difficulty;
    private int pendingScore;
    private String pendingRoundId;
    private boolean isWriting;
    private int queryVersion;
    private RankEntryDialog entryDialog;

    /**
     * 构造从主菜单直接查看本地排行榜的跳转意图。
     *
     * @param context 发起跳转的页面或上下文
     * @param difficulty 打开页面时默认选中的难度标签
     * @return 启动 {@link RankActivity} 所需的 {@link Intent}
     */
    static Intent createIntent(Context context, Difficulty difficulty) {
        return new Intent(context, RankActivity.class).putExtra(DIFFICULTY_KEY, difficulty.name());
    }

    /**
     * 构造从对局结算跳转保存本局成绩的意图，附带最终得分和局编号。
     *
     * @param context 发起跳转的页面或上下文
     * @param difficulty 本局对应的游戏难度
     * @param score 本局最终得分
     * @param roundId 本局唯一编号，用于写入数据库时防重
     * @return 携带待保存成绩的 {@link Intent}
     */
    static Intent createResultIntent(Context context, Difficulty difficulty, int score, String roundId) {
        return createIntent(context, difficulty).putExtra(SCORE_KEY, score).putExtra(ROUND_KEY, roundId);
    }

    /**
     * 由 Android 在页面创建时调用，负责恢复当前难度与待保存成绩、绑定界面控件并加载对应榜单。
     *
     * @param savedInstanceState 页面重建时保存的状态包，首次进入时为 {@code null}
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rank);
        ScreenInsets.applyTo(findViewById(R.id.rank_root));
        Bundle state = savedInstanceState != null ? savedInstanceState : getIntent().getExtras();
        difficulty = Difficulty.fromName(state == null ? null : state.getString(DIFFICULTY_KEY));
        pendingScore = state == null ? NO_PENDING_SCORE : state.getInt(SCORE_KEY, NO_PENDING_SCORE);
        pendingRoundId = state == null ? null : state.getString(ROUND_KEY);
        dao = SQLiteRankDao.getInstance(this);

        setupViews();
        loadRanking();
        if (pendingScore >= 0 && pendingRoundId != null) {
            showEntryDialog(pendingScore, pendingRoundId);
        }
    }

    /** 查找布局中的按钮、列表和难度标签并注册点击与列表适配逻辑。 */
    private void setupViews() {
        status = findViewById(R.id.rank_status);
        addButton = findViewById(R.id.rank_add);
        addButton.setOnClickListener(view -> showEntryDialog(NO_PENDING_SCORE, UUID.randomUUID().toString()));
        findViewById(R.id.rank_back).setOnClickListener(view -> finish());

        ListView list = findViewById(R.id.rank_list);
        adapter = new RankAdapter(this, this::confirmDelete);
        list.setEmptyView(status);
        list.setAdapter(adapter);

        filters.put(Difficulty.EASY, findViewById(R.id.rank_easy));
        filters.put(Difficulty.NORMAL, findViewById(R.id.rank_normal));
        filters.put(Difficulty.HARD, findViewById(R.id.rank_hard));
        filters.forEach((mode, button) -> {
            button.setSelected(mode == difficulty);
            button.setOnClickListener(view -> selectDifficulty(mode));
        });
    }

    /**
     * 切换当前展示的难度标签并重新查库；若点击的就是当前难度或正在写入数据库则忽略。
     *
     * @param selected 用户点击的目标难度
     */
    private void selectDifficulty(Difficulty selected) {
        if (difficulty == selected || isWriting) {
            return;
        }
        difficulty = selected;
        filters.forEach((mode, button) -> button.setSelected(mode == selected));
        loadRanking();
    }

    /** 递增查询版本号并在后台读取当前难度的榜单，丢弃切换难度后才迟到的旧查询结果。 */
    private void loadRanking() {
        Difficulty requested = difficulty;
        int version = ++queryVersion;
        showStatus(R.string.rank_loading, false);
        adapter.replaceRecords(List.of());
        runOnDatabase(() -> dao.list(requested), records -> {
            if (version == queryVersion) {
                showRecords(records);
            }
        }, () -> {
            if (version == queryVersion) {
                showStatus(R.string.rank_load_failed, true);
            }
        });
    }

    /**
     * 弹出成绩录入框并在校验通过后提交写库与刷新；写库中或已有弹窗时直接忽略。
     *
     * @param roundScore 结算带入的固定分数，手动添加时为 {@link #NO_PENDING_SCORE}
     * @param roundId 本次保存使用的唯一局编号
     */
    private void showEntryDialog(int roundScore, String roundId) {
        if (isWriting || entryDialog != null) {
            return;
        }
        Difficulty entryDifficulty = difficulty;
        entryDialog = new RankEntryDialog(this, roundScore, (name, score) -> {
            long playedAt = System.currentTimeMillis();
            saveChange(() -> dao.save(entryDifficulty, roundId, name, score, playedAt), () -> {
                pendingScore = NO_PENDING_SCORE;
                pendingRoundId = null;
                entryDialog.dismiss();
            });
        });
        entryDialog.onDismiss(() -> {
            entryDialog = null;
            if (roundScore >= 0) {
                pendingScore = NO_PENDING_SCORE;
                pendingRoundId = null;
            }
        });
    }

    /**
     * 弹出二次确认对话框，用户确认后按数据库行 ID 删除指定成绩并重新查询榜单。
     *
     * @param entry 用户点击删除按钮对应的排行榜记录
     */
    private void confirmDelete(RankEntry entry) {
        if (isWriting) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_rank)
                .setMessage(getString(R.string.delete_rank_prompt, entry.name()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, button) ->
                        saveChange(() -> dao.delete(entry.id()), () -> {}))
                .show();
    }

    /**
     * 在同一次后台任务中顺序执行数据库修改与重查当前难度榜单，期间禁用交互以防并发操作。
     *
     * @param change 需要在后台执行的保存或删除动作
     * @param onSuccess 写入和重查都成功并在主线程刷新列表后执行的收尾动作
     */
    private void saveChange(Runnable change, Runnable onSuccess) {
        setWriting(true);
        Difficulty requested = difficulty;
        runOnDatabase(() -> {
            change.run();
            return dao.list(requested);
        }, records -> {
            setWriting(false);
            showRecords(records);
            onSuccess.run();
        }, () -> {
            setWriting(false);
            Toast.makeText(this, R.string.rank_write_failed, Toast.LENGTH_SHORT).show();
        });
    }

    /**
     * 同步更新写库忙碌状态，并统一禁用或启用添加按钮、难度切换标签和录入弹窗。
     *
     * @param isWriting 正在执行写库任务时为 {@code true}，完成后为 {@code false}
     */
    private void setWriting(boolean isWriting) {
        this.isWriting = isWriting;
        addButton.setEnabled(!isWriting);
        filters.values().forEach(button -> button.setEnabled(!isWriting));
        if (entryDialog != null) {
            entryDialog.setSaving(isWriting);
        }
    }

    /**
     * 用最新查到的记录刷新列表，同时把空视图文案切回空榜提示。
     *
     * @param records 当前难度的最新成绩列表
     */
    private void showRecords(List<RankEntry> records) {
        showStatus(R.string.rank_empty, false);
        adapter.replaceRecords(records);
    }

    /**
     * 更新列表空状态提示文字，并在失败状态下允许点击提示区重新加载。
     *
     * @param textId 提示文字对应的字符串资源 ID
     * @param isRetry 允许点击重新查询时为 {@code true}，仅展示提示时为 {@code false}
     */
    private void showStatus(int textId, boolean isRetry) {
        status.setText(textId);
        status.setOnClickListener(isRetry ? view -> loadRanking() : null);
        status.setClickable(isRetry);
    }

    /**
     * 将数据库读写任务提交到后台单线程队列执行，并在成功后或发生 {@link SQLException} 时切回主线程回调。
     *
     * @param task 在后台线程执行的数据库操作，返回操作结果
     * @param onSuccess 任务成功时在主线程接收结果的回调
     * @param onError 数据库异常时在主线程执行的失败回调
     * @param <T> 后台任务返回的数据类型
     */
    private <T> void runOnDatabase(Supplier<T> task, Consumer<T> onSuccess, Runnable onError) {
        DATABASE_QUEUE.execute(() -> {
            try {
                T result = task.get();
                onActiveScreen(() -> onSuccess.accept(result));
            } catch (SQLException exception) {
                Log.e(TAG, "Ranking storage failed", exception);
                onActiveScreen(onError);
            }
        });
    }

    /**
     * 将界面更新动作投递到主线程，仅在当前页面尚未关闭或销毁时执行。
     *
     * @param change 需要在主线程运行的界面更新代码
     */
    private void onActiveScreen(Runnable change) {
        mainHandler.post(() -> {
            if (!isDestroyed() && !isFinishing()) {
                change.run();
            }
        });
    }

    /**
     * 在页面重建前保存当前选中的难度以及尚未保存的结算得分和局编号。
     *
     * @param state 系统提供的状态保存容器
     */
    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString(DIFFICULTY_KEY, difficulty.name());
        state.putInt(SCORE_KEY, pendingScore);
        state.putString(ROUND_KEY, pendingRoundId);
        super.onSaveInstanceState(state);
    }
}

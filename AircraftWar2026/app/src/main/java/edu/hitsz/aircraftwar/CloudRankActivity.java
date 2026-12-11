package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.SQLException;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.net.CloudScore;
import edu.hitsz.aircraftwar.net.ScoreSubmission;
import edu.hitsz.aircraftwar.network.CloudRankClient;
import edu.hitsz.aircraftwar.rank.RankAdapter;
import edu.hitsz.aircraftwar.rank.RankDao;
import edu.hitsz.aircraftwar.rank.RankEntry;
import edu.hitsz.aircraftwar.rank.SQLiteRankDao;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 显示云排行榜，并从本地成绩中选择记录上传。
 * 后台队列执行网络和数据库操作，主线程统一处理提示、按钮状态与请求结果。
 */
public final class CloudRankActivity extends Activity {
    private static final String EXTRA_HOST = "host";
    private static final String STATE_DIFFICULTY = "difficulty";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final EnumMap<Difficulty, Button> filters = new EnumMap<>(Difficulty.class);

    private Difficulty difficulty = Difficulty.EASY;
    private CloudRankClient client;
    private RankDao localRanks;
    private RankAdapter adapter;
    private TextView status;
    private Button refresh;
    private Button upload;

    /**
     * 创建携带服务器地址的云榜跳转请求。
     *
     * @param context 发起跳转的页面上下文
     * @param host 云榜服务端的主机名或 IP 地址
     * @return 打开云榜页面的请求
     */
    static Intent createIntent(Context context, String host) {
        return new Intent(context, CloudRankActivity.class).putExtra(EXTRA_HOST, host);
    }

    /**
     * 由 Android 创建页面时调用，恢复难度、绑定控件并首次查榜。
     *
     * @param savedInstanceState 页面重建时交还的状态，首次打开时为 {@code null}
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rank);
        ScreenInsets.applyTo(findViewById(R.id.rank_root));
        if (savedInstanceState != null) {
            difficulty = Difficulty.fromName(savedInstanceState.getString(STATE_DIFFICULTY));
        }
        client = new CloudRankClient(getIntent().getStringExtra(EXTRA_HOST));
        localRanks = SQLiteRankDao.getInstance(this);
        bindViews();
        loadRanking();
    }

    /** 复用本地排行榜布局，绑定云榜的刷新、上传和难度切换动作。 */
    private void bindViews() {
        TextView title = findViewById(R.id.rank_title);
        title.setText(R.string.cloud_rank_title);
        findViewById(R.id.rank_back).setOnClickListener(view -> finish());
        findViewById(R.id.rank_action_column).setVisibility(View.GONE);
        refresh = findViewById(R.id.rank_refresh);
        refresh.setVisibility(View.VISIBLE);
        refresh.setOnClickListener(view -> loadRanking());
        status = findViewById(R.id.rank_status);
        upload = findViewById(R.id.rank_add);
        upload.setText(R.string.cloud_upload);
        upload.setOnClickListener(view -> pickLocalScore());

        ListView list = findViewById(R.id.rank_list);
        adapter = new RankAdapter(this, null);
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
     * 切换到不同难度时重新查榜。
     *
     * @param mode 玩家选择的难度
     */
    private void selectDifficulty(Difficulty mode) {
        if (difficulty == mode) {
            return;
        }
        difficulty = mode;
        filters.forEach((item, button) -> button.setSelected(item == mode));
        loadRanking();
    }

    /** 清空旧列表并显示加载提示，在后台查榜后展示记录或提供点击重试。 */
    private void loadRanking() {
        Difficulty mode = difficulty;
        showStatus(R.string.cloud_loading, false);
        adapter.replaceRecords(List.of());
        runRequest(() -> client.list(mode.name()), this::showRanking,
                () -> showStatus(R.string.cloud_load_failed, true));
    }

    /**
     * 把云榜记录转换为共用适配器的数据，并恢复空榜提示。
     *
     * @param scores 服务端返回的当前难度成绩
     */
    private void showRanking(List<CloudScore> scores) {
        showStatus(R.string.cloud_empty, false);
        adapter.replaceRecords(scores.stream()
                .map(score -> new RankEntry(score.id(), score.name(), score.score(),
                        score.playedAt(), null))
                .collect(Collectors.toList()));
    }

    /**
     * 在主线程统一设置空列表区域的提示和重试动作。
     *
     * @param message 提示文字的资源编号
     * @param canRetry 是否允许点击提示重新查榜
     */
    private void showStatus(int message, boolean canRetry) {
        status.setText(message);
        status.setOnClickListener(canRetry ? view -> loadRanking() : null);
        status.setClickable(canRetry);
    }

    /** 在后台读取当前难度的本地成绩，成功后供玩家选择上传记录。 */
    private void pickLocalScore() {
        Difficulty mode = difficulty;
        runRequest(() -> localRanks.list(mode), entries -> showScorePicker(mode, entries),
                () -> toast(R.string.cloud_local_error));
    }

    /**
     * 展示本地成绩选项，没有记录时仅提示空榜。
     *
     * @param mode 这些记录所属的难度
     * @param entries 本地数据库返回的成绩
     */
    private void showScorePicker(Difficulty mode, List<RankEntry> entries) {
        if (entries.isEmpty()) {
            toast(R.string.cloud_local_empty);
            return;
        }
        String[] choices = entries.stream()
                .map(entry -> getString(R.string.cloud_score_item, entry.name(), entry.score()))
                .toArray(String[]::new);
        new AlertDialog.Builder(this)
                .setTitle(R.string.cloud_pick_score)
                .setItems(choices, (dialog, position) -> uploadScore(mode, entries.get(position)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * 上传所选记录，成功后重新查榜，失败时提示并保留当前列表。
     *
     * @param mode 成绩所属难度
     * @param entry 玩家选择的完整本地记录
     */
    private void uploadScore(Difficulty mode, RankEntry entry) {
        runRequest(() -> {
            client.upload(new ScoreSubmission(entry.roundId(), mode.name(), entry.name(), entry.score()));
            return null;
        }, unused -> {
            toast(R.string.cloud_uploaded);
            loadRanking();
        }, () -> toast(R.string.cloud_upload_failed));
    }

    /**
     * 统一锁定按钮、执行后台任务，并将成功或失败动作交给主线程收尾。
     *
     * @param request 网络或数据库任务
     * @param onSuccess 在主线程消费任务结果的动作
     * @param onError 在主线程显示失败状态的动作
     * @param <T> 任务结果的类型
     */
    private <T> void runRequest(Request<T> request, Consumer<T> onSuccess, Runnable onError) {
        setBusy(true);
        worker.execute(() -> {
            Runnable update;
            try {
                T result = request.run();
                update = () -> onSuccess.accept(result);
            } catch (IOException | IllegalArgumentException | SQLException exception) {
                Log.w("AircraftWarCloud", "Could not complete ranking request", exception);
                update = onError;
            }
            finishRequest(update);
        });
    }

    /**
     * 仅在页面仍有效时回主线程解除忙碌状态，再执行本次请求的结果动作。
     *
     * @param update 成功或失败时对应的界面更新
     */
    private void finishRequest(Runnable update) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) {
                setBusy(false);
                update.run();
            }
        });
    }

    /**
     * 在请求前后统一禁用或恢复重试区、刷新、上传和难度按钮。
     *
     * @param isBusy 是否正在执行请求
     */
    private void setBusy(boolean isBusy) {
        status.setEnabled(!isBusy);
        refresh.setEnabled(!isBusy);
        upload.setEnabled(!isBusy);
        filters.values().forEach(button -> button.setEnabled(!isBusy));
    }

    /**
     * 在主线程显示操作结果的短提示。
     *
     * @param message 提示文字的资源编号
     */
    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /**
     * 由 Android 保存页面状态时记录当前难度。
     *
     * @param state 系统提供的状态容器
     */
    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString(STATE_DIFFICULTY, difficulty.name());
        super.onSaveInstanceState(state);
    }

    /** 由 Android 销毁页面时停止接收新任务，并取消尚未执行的任务。 */
    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    /**
     * 允许抛出网络异常的后台任务，用于接收请求 Lambda。
     *
     * @param <T> 任务结果的类型
     */
    private interface Request<T> {
        /**
         * 在后台队列执行任务。
         *
         * @return 本次任务的结果
         * @throws IOException 网络请求失败
         */
        T run() throws IOException;
    }
}

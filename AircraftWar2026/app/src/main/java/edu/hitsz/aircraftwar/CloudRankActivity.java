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

    static Intent createIntent(Context context, String host) {
        return new Intent(context, CloudRankActivity.class).putExtra(EXTRA_HOST, host);
    }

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

    private void selectDifficulty(Difficulty mode) {
        if (difficulty != mode) {
            difficulty = mode;
            filters.forEach((item, button) -> button.setSelected(item == mode));
            loadRanking();
        }
    }

    private void loadRanking() {
        Difficulty mode = difficulty;
        status.setText(R.string.cloud_loading);
        status.setOnClickListener(null);
        status.setClickable(false);
        adapter.replaceRecords(List.of());
        runRequest(() -> client.list(mode.name()), scores -> {
            status.setText(R.string.cloud_empty);
            adapter.replaceRecords(scores.stream()
                    .map(score -> new RankEntry(score.id(), score.name(), score.score(),
                            score.playedAt(), null))
                    .collect(Collectors.toList()));
        }, () -> {
            status.setText(R.string.cloud_load_failed);
            status.setOnClickListener(view -> loadRanking());
        });
    }

    private void pickLocalScore() {
        Difficulty mode = difficulty;
        runRequest(() -> localRanks.list(mode), entries -> showScorePicker(mode, entries),
                () -> toast(R.string.cloud_local_error));
    }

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

    private void uploadScore(Difficulty mode, RankEntry entry) {
        runRequest(() -> {
            client.upload(new ScoreSubmission(entry.roundId(), mode.name(), entry.name(), entry.score()));
            return null;
        }, unused -> {
            toast(R.string.cloud_uploaded);
            loadRanking();
        }, () -> toast(R.string.cloud_upload_failed));
    }

    private <T> void runRequest(Request<T> request, Consumer<T> onSuccess, Runnable onError) {
        setBusy(true);
        worker.execute(() -> {
            try {
                T result = request.run();
                finishRequest(() -> onSuccess.accept(result));
            } catch (IOException | IllegalArgumentException | SQLException exception) {
                Log.w("AircraftWarCloud", "Could not complete ranking request", exception);
                finishRequest(onError);
            }
        });
    }

    private void finishRequest(Runnable update) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) {
                setBusy(false);
                update.run();
            }
        });
    }

    private void setBusy(boolean isBusy) {
        status.setEnabled(!isBusy);
        refresh.setEnabled(!isBusy);
        upload.setEnabled(!isBusy);
        filters.values().forEach(button -> button.setEnabled(!isBusy));
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString(STATE_DIFFICULTY, difficulty.name());
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private interface Request<T> {
        T run() throws IOException;
    }
}

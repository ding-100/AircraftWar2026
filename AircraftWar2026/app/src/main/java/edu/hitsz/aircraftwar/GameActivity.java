package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import edu.hitsz.aircraftwar.game.Difficulty;
import edu.hitsz.aircraftwar.game.GameEvent;
import edu.hitsz.aircraftwar.music.GameAudio;
import edu.hitsz.aircraftwar.network.BattleMatch;

import java.util.UUID;

public final class GameActivity extends Activity {
    private static final String EXTRA_DIFFICULTY = "difficulty";
    private static final String EXTRA_SOUND_ENABLED = "sound_enabled";
    private static final String EXTRA_BATTLE_HOST = "battle_host";
    private static final String STATE_ROUND = "round_id";
    private static final String STATE_SCORE = "score";
    private static final int IN_PROGRESS = -1;

    private final Handler gameHandler = new Handler(Looper.getMainLooper(), this::handleGameMessage);
    private FrameLayout gameContainer;
    private BaseGame game;
    private BattleMatch battle;
    private TextView battleStatus;
    private GameAudio audio;
    private Difficulty difficulty;
    private String roundId;
    private int finalScore = IN_PROGRESS;
    private boolean isResumed;
    private AlertDialog resultDialog;

    static Intent createIntent(Context context, Difficulty difficulty, boolean isSoundEnabled) {
        return new Intent(context, GameActivity.class)
                .putExtra(EXTRA_DIFFICULTY, difficulty.name())
                .putExtra(EXTRA_SOUND_ENABLED, isSoundEnabled);
    }

    static Intent createBattleIntent(Context context, String host, boolean isSoundEnabled) {
        return createIntent(context, Difficulty.NORMAL, isSoundEnabled).putExtra(EXTRA_BATTLE_HOST, host);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game);
        ScreenInsets.applyTo(findViewById(R.id.game_root));
        gameContainer = findViewById(R.id.game_container);
        difficulty = Difficulty.fromName(getIntent().getStringExtra(EXTRA_DIFFICULTY));
        if (savedInstanceState != null) {
            finalScore = savedInstanceState.getInt(STATE_SCORE, IN_PROGRESS);
            roundId = savedInstanceState.getString(STATE_ROUND);
        }
        TextView title = findViewById(R.id.game_difficulty);
        title.setText(DifficultyLabels.nameOf(difficulty));
        findViewById(R.id.game_back).setOnClickListener(view -> finish());

        if (getIntent().getBooleanExtra(EXTRA_SOUND_ENABLED, true)) {
            audio = new GameAudio(getApplicationContext());
        }
        String host = getIntent().getStringExtra(EXTRA_BATTLE_HOST);
        if (host != null) {
            startBattle(host, savedInstanceState);
        } else if (finalScore == IN_PROGRESS) {
            startRound();
        }
    }

    private void startBattle(String host, Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            finish();
            return;
        }
        battleStatus = findViewById(R.id.battle_status);
        battleStatus.setVisibility(View.VISIBLE);
        TextView title = findViewById(R.id.game_difficulty);
        title.setText(R.string.online_battle);
        battle = new BattleMatch(gameHandler::post, this::renderBattle);
        battle.connect(host);
    }

    private void startRound() {
        finalScore = IN_PROGRESS;
        roundId = UUID.randomUUID().toString();
        gameContainer.removeAllViews();
        game = new BaseGame(this, difficulty, gameHandler);
        gameContainer.addView(game);
        if (audio != null) {
            audio.startRound();
            if (isResumed) {
                audio.setForeground(true);
            }
        }
        game.setScreenActive(isResumed);
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        if (battle != null) {
            BattleMatch.State state = battle.state();
            if (audio != null && game != null && !state.phase().isTerminal()) {
                audio.setForeground(true);
            }
            renderBattle(state);
            if (game != null && state.phase() == BattleMatch.Phase.PLAYING) {
                game.setScreenActive(true);
            }
        } else if (!isFinishing()) {
            if (audio != null) {
                audio.setForeground(true);
            }
            if (game != null && finalScore == IN_PROGRESS) {
                game.setScreenActive(true);
            } else if (finalScore != IN_PROGRESS) {
                showResult();
            }
        }
    }

    @Override
    protected void onPause() {
        isResumed = false;
        if (game != null) {
            game.setScreenActive(false);
        }
        if (audio != null) {
            audio.setForeground(false);
        }
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_SCORE, finalScore);
        outState.putString(STATE_ROUND, roundId);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        gameHandler.removeCallbacksAndMessages(null);
        if (battle != null) {
            battle.close();
        }
        if (audio != null) {
            audio.release();
        }
        super.onDestroy();
    }

    private boolean handleGameMessage(Message message) {
        if (message.what != BaseGame.FRAME_EVENTS || isFinishing() || isDestroyed()) {
            return false;
        }
        BaseGame.FrameEvents frame = (BaseGame.FrameEvents) message.obj;
        if (audio != null) {
            audio.playEvents(frame.events());
        }
        boolean gameOver = frame.events().contains(GameEvent.GAME_OVER);
        if (battle != null) {
            battle.reportScore(frame.score(), gameOver);
        } else if (gameOver) {
            finalScore = frame.score();
            showResult();
        }
        return true;
    }

    private void renderBattle(BattleMatch.State state) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        String status = switch (state.phase()) {
            case CONNECTING -> getString(R.string.battle_connecting);
            case WAITING -> getString(R.string.battle_waiting);
            case PLAYING -> getString(state.isOpponentFinished() ? R.string.battle_opponent_dead
                    : R.string.battle_opponent_score, state.opponentScore());
            case LOCAL_FINISHED -> getString(R.string.battle_local_finished, state.opponentScore());
            case FINISHED -> getString(R.string.battle_final_scores, state.score(), state.opponentScore());
            case OPPONENT_LEFT -> getString(R.string.battle_opponent_left);
            case DISCONNECTED -> getString(R.string.battle_disconnected);
        };
        battleStatus.setText(status);
        if (state.phase() == BattleMatch.Phase.PLAYING && game == null) {
            startRound();
        } else if (state.phase().isTerminal()) {
            if (game != null) {
                game.setScreenActive(false);
            }
            if (audio != null && state.phase() != BattleMatch.Phase.FINISHED) {
                audio.setForeground(false);
            }
            showBattleResult(state, status);
        }
    }

    private void showBattleResult(BattleMatch.State state, String status) {
        if (!isResumed || resultDialog != null) {
            return;
        }
        boolean hasResult = state.phase() == BattleMatch.Phase.FINISHED;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(hasResult ? battleOutcome(state) : R.string.battle_ended)
                .setMessage(status)
                .setNegativeButton(R.string.return_to_menu, (unused, button) -> finish())
                .setCancelable(false);
        if (hasResult) {
            dialog.setPositiveButton(R.string.save_round, (unused, button) ->
                    saveResult(state.score()));
        }
        resultDialog = dialog.show();
        resultDialog.setOnDismissListener(unused -> resultDialog = null);
    }

    private int battleOutcome(BattleMatch.State state) {
        return switch (state.outcome()) {
            case WIN -> R.string.battle_won;
            case LOSS -> R.string.battle_lost;
            case DRAW -> R.string.battle_draw;
        };
    }

    private void saveResult(int score) {
        startActivity(RankActivity.createResultIntent(this, difficulty, score, roundId));
        finish();
    }

    private void showResult() {
        if (!isResumed || isFinishing() || resultDialog != null) {
            return;
        }
        resultDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.game_over)
                .setMessage(getString(R.string.final_score, finalScore))
                .setPositiveButton(R.string.save_round, (dialog, button) -> saveResult(finalScore))
                .setNeutralButton(R.string.play_again, (dialog, button) -> startRound())
                .setNegativeButton(R.string.return_to_menu, (dialog, button) -> finish())
                .setCancelable(false)
                .create();
        resultDialog.setOnDismissListener(dialog -> resultDialog = null);
        resultDialog.show();
    }
}

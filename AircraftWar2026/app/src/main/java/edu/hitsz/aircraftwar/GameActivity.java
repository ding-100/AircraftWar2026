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

/**
 * 对局页面，承载单机闯关和双人联机对战。
 * 在主线程协调游戏画布 {@link BaseGame}、音频 {@link GameAudio}、联机状态机 {@link BattleMatch} 和结算弹窗。
 */
public final class GameActivity extends Activity {
    /** 页面跳转时携带的难度名称。 */
    private static final String EXTRA_DIFFICULTY = "difficulty";
    /** 页面跳转时携带的声音总开关。 */
    private static final String EXTRA_SOUND_ENABLED = "sound_enabled";
    /** 联机入口携带的服务器地址，单机入口不传此项。 */
    private static final String EXTRA_BATTLE_HOST = "battle_host";
    /** 页面重建时恢复的局编号。 */
    private static final String STATE_ROUND = "round_id";
    /** 页面重建时恢复的最终得分。 */
    private static final String STATE_SCORE = "score";
    /** 尚未结算的标记，与合法的零分成绩区分。 */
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

    /**
     * 构造打开单机对局页面的意图，附带选中的难度和声音开关状态。
     *
     * @param context 发起跳转的页面或上下文
     * @param difficulty 本局使用的游戏难度
     * @param isSoundEnabled 是否开启背景音乐与音效
     * @return 启动 {@link GameActivity} 所需的 {@link Intent}
     */
    static Intent createIntent(Context context, Difficulty difficulty, boolean isSoundEnabled) {
        return new Intent(context, GameActivity.class)
                .putExtra(EXTRA_DIFFICULTY, difficulty.name())
                .putExtra(EXTRA_SOUND_ENABLED, isSoundEnabled);
    }

    /**
     * 构造打开双人联机对战页面的意图，联机模式固定使用普通难度并附带服务端地址。
     *
     * @param context 发起跳转的页面或上下文
     * @param host 对战服务端的主机名或 IP 地址
     * @param isSoundEnabled 是否开启背景音乐与音效
     * @return 启动联机模式 {@link GameActivity} 所需的 {@link Intent}
     */
    static Intent createBattleIntent(Context context, String host, boolean isSoundEnabled) {
        return createIntent(context, Difficulty.NORMAL, isSoundEnabled).putExtra(EXTRA_BATTLE_HOST, host);
    }

    /**
     * 由 Android 在页面创建时调用，负责加载布局、恢复保存的结算状态，并按入口启动单机或联机流程。
     *
     * @param savedInstanceState 页面被系统回收重建时传回的临时状态，首次进入时为 {@code null}
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // savedInstanceState 只恢复最终得分和局编号，正在进行的对局仍会重新开始。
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

    /**
     * 初始化联机对战状态栏并连接服务端。页面重建时不重连，直接关闭以避免旧对局状态错乱。
     *
     * @param host 对战服务端的主机名或 IP 地址
     * @param savedInstanceState 页面重建时传入的状态，非空说明已脱离原联机连接
     */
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

    /** 重置本局成绩与局编号，创建新的 {@link BaseGame} 画布并启动对应音频与绘制循环。 */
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

    /** 由 Android 在页面回到前台时调用，恢复音频播放、刷新联机界面并唤醒游戏循环。 */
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
            return;
        }
        if (isFinishing()) {
            return;
        }
        if (audio != null) {
            audio.setForeground(true);
        }
        if (finalScore != IN_PROGRESS) {
            showResult();
        } else if (game != null) {
            game.setScreenActive(true);
        }
    }

    /** 由 Android 在页面退到后台或被遮挡时调用，暂停游戏循环与音频播放。 */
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

    /**
     * 在页面可能被系统销毁前保存当前最终得分与局编号，供重建后恢复结算弹窗。
     *
     * @param outState 系统提供的状态保存容器
     */
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_SCORE, finalScore);
        outState.putString(STATE_ROUND, roundId);
        super.onSaveInstanceState(outState);
    }

    /** 由 Android 在页面销毁前调用，清空未处理的帧消息，并关闭联机连接与音频资源。 */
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

    /**
     * 在主线程处理游戏线程通过 {@link Handler} 发来的单帧事件，触发音效、上报联机得分或弹出结算。
     *
     * @param message 游戏线程投递的消息，{@code what} 为 {@link BaseGame#FRAME_EVENTS}
     * @return 消息已被当前页面消费时返回 {@code true}，否则返回 {@code false}
     */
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

    /**
     * 根据 {@link BattleMatch} 的最新状态刷新顶部提示文字，并在开局或终态时启停游戏与弹出结果。
     *
     * @param state 主线程上最新的联机对战状态快照
     */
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

    /**
     * 在联机对局结束、对手离开或连接断开时显示不可取消的结算对话框。
     *
     * @param state 终态时的联机状态，用于判断是否有胜负结果与己方最终得分
     * @param status 显示在对话框正文中的状态说明文本
     */
    private void showBattleResult(BattleMatch.State state, String status) {
        boolean hasResult = state.phase() == BattleMatch.Phase.FINISHED;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(hasResult ? battleOutcome(state) : R.string.battle_ended)
                .setMessage(status);
        if (hasResult) {
            dialog.setPositiveButton(R.string.save_round, (unused, button) ->
                    saveResult(state.score()));
        }
        showResultDialog(dialog);
    }

    /**
     * 将服务端返回的胜负结果映射为对应的中文标题字符串资源 ID。
     *
     * @param state 已结算的联机状态，其 {@code outcome()} 非空
     * @return 对应胜、负或平局的字符串资源 ID
     */
    private int battleOutcome(BattleMatch.State state) {
        return switch (state.outcome()) {
            case WIN -> R.string.battle_won;
            case LOSS -> R.string.battle_lost;
            case DRAW -> R.string.battle_draw;
        };
    }

    /**
     * 带着本局难度、得分和局编号跳转到本地排行榜页面保存成绩，并关闭当前对局页面。
     *
     * @param score 本局最终得分
     */
    private void saveResult(int score) {
        startActivity(RankActivity.createResultIntent(this, difficulty, score, roundId));
        finish();
    }

    /** 在单机对局结束且页面位于前台时弹出结算框，提供保存成绩、再来一局和返回菜单三个选项。 */
    private void showResult() {
        showResultDialog(new AlertDialog.Builder(this)
                .setTitle(R.string.game_over)
                .setMessage(getString(R.string.final_score, finalScore))
                .setPositiveButton(R.string.save_round, (dialog, button) -> saveResult(finalScore))
                .setNeutralButton(R.string.play_again, (dialog, button) -> startRound()));
    }

    /**
     * 统一显示单机与联机的结算框，负责前台检查、防止重复弹窗和关闭后的引用清理。
     *
     * @param builder 已配置标题、正文和模式专属按钮的弹窗构建器
     */
    private void showResultDialog(AlertDialog.Builder builder) {
        if (!isResumed || isFinishing() || resultDialog != null) {
            return;
        }
        resultDialog = builder
                .setNegativeButton(R.string.return_to_menu, (dialog, button) -> finish())
                .setCancelable(false)
                .create();
        resultDialog.setOnDismissListener(dialog -> resultDialog = null);
        resultDialog.show();
    }
}

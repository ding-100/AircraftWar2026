package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Switch;

import edu.hitsz.aircraftwar.game.Difficulty;

public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Android 创建主菜单时调用这里。先加载 XML 布局，之后才能按 ID 找到控件。
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        ScreenInsets.applyTo(findViewById(R.id.menu_root));
        // 让封面图片沿面板的圆角边缘裁切，避免盖住圆角。
        findViewById(R.id.menu_art).setClipToOutline(true);

        // 先恢复上次保存的开关状态，再注册监听。用户切换时，isChecked 就是新的值。
        Switch music = findViewById(R.id.music_switch);
        music.setChecked(MusicSettings.isEnabled(this));
        music.setOnCheckedChangeListener((button, isChecked) ->
                MusicSettings.setEnabled(this, isChecked));

        // 点下按钮时才执行箭头后面的代码。三个按钮共用 launch，各自传入对应难度。
        findViewById(R.id.play_easy).setOnClickListener(view -> launch(Difficulty.EASY));
        findViewById(R.id.play_normal).setOnClickListener(view -> launch(Difficulty.NORMAL));
        findViewById(R.id.play_hard).setOnClickListener(view -> launch(Difficulty.HARD));

        // 联机和云榜都先弹出地址输入框。用户确认有效地址后，弹窗才把 host 交给箭头后的代码。
        findViewById(R.id.play_online).setOnClickListener(view ->
                ServerAddressDialog.show(this, R.string.online_battle, host ->
                        startActivity(GameActivity.createBattleIntent(this, host, MusicSettings.isEnabled(this)))));
        findViewById(R.id.show_cloud_ranking).setOnClickListener(view ->
                ServerAddressDialog.show(this, R.string.cloud_rank_title, host ->
                        startActivity(CloudRankActivity.createIntent(this, host))));
        // 本地排行榜直接打开，默认先显示简单难度的记录。
        findViewById(R.id.show_ranking).setOnClickListener(view ->
                startActivity(RankActivity.createIntent(this, Difficulty.EASY)));
    }

    private void launch(Difficulty difficulty) {
        // Intent 告诉 Android 要打开哪个页面，也把选中的难度和当前声音设置传过去。
        startActivity(GameActivity.createIntent(this, difficulty, MusicSettings.isEnabled(this)));
    }
}

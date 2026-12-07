package edu.hitsz.aircraftwar.rank;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import edu.hitsz.aircraftwar.R;

import java.util.function.BiConsumer;

/**
 * 本地排行榜的成绩录入与保存弹窗。
 * 既支持结算跳转后仅补填玩家姓名（锁定本局分数），也支持手动添加时同时输入姓名与分数并进行合法性校验。
 */
public final class RankEntryDialog {
    private final Activity activity;
    private final AlertDialog dialog;
    private final EditText nameInput;
    private final EditText scoreInput;
    private final int roundScore;

    /**
     * 创建并立即展示录入弹窗，根据 {@code roundScore} 决定展示固定本局分数还是开放分数输入框。
     *
     * @param activity 弹窗依附的排行榜页面
     * @param roundScore 结算带入的非负本局得分；传入负数（如 {@code -1}）表示手动录入模式
     * @param onSave 姓名与分数均通过校验后执行的保存回调，依次传入姓名和分数
     */
    public RankEntryDialog(Activity activity, int roundScore, BiConsumer<String, Integer> onSave) {
        this.activity = activity;
        this.roundScore = roundScore;
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_rank_entry, null);
        nameInput = form.findViewById(R.id.entry_name);
        nameInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        scoreInput = form.findViewById(R.id.entry_score);
        scoreInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});

        if (roundScore >= 0) {
            TextView result = form.findViewById(R.id.entry_final_score);
            result.setText(activity.getString(R.string.final_score, roundScore));
            result.setVisibility(View.VISIBLE);
            scoreInput.setVisibility(View.GONE);
        }

        dialog = new AlertDialog.Builder(activity)
                .setTitle(roundScore >= 0 ? R.string.save_round : R.string.add_rank)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> submit(onSave));
    }

    /**
     * 校验姓名非空和分数为合法非负整数；任一项不合法时在对应输入框提示错误，全部合法后调用保存回调。
     *
     * @param onSave 校验通过后接收合法姓名与分数的保存动作
     */
    private void submit(BiConsumer<String, Integer> onSave) {
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            nameInput.setError(activity.getString(R.string.enter_player_name));
            nameInput.requestFocus();
            return;
        }

        int score;
        try {
            score = roundScore >= 0 ? roundScore : Integer.parseInt(scoreInput.getText().toString());
            if (score < 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException exception) {
            scoreInput.setError(activity.getString(R.string.enter_valid_score));
            scoreInput.requestFocus();
            return;
        }
        onSave.accept(name, score);
    }

    /**
     * 在后台写库期间锁定或恢复弹窗按钮、输入框和取消能力，防止重复提交。
     *
     * @param isSaving 正在写入数据库时为 {@code true}，完成后为 {@code false}
     */
    public void setSaving(boolean isSaving) {
        dialog.setCancelable(!isSaving);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!isSaving);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!isSaving);
        nameInput.setEnabled(!isSaving);
        scoreInput.setEnabled(!isSaving);
    }

    /**
     * 注册弹窗关闭时的收尾回调，用于让页面清空当前弹窗引用和待保存状态。
     *
     * @param action 弹窗关闭后要执行的操作
     */
    public void onDismiss(Runnable action) {
        dialog.setOnDismissListener(unused -> action.run());
    }

    /** 关闭当前录入弹窗。 */
    public void dismiss() {
        dialog.dismiss();
    }
}

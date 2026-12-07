package edu.hitsz.aircraftwar.rank;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;

import edu.hitsz.aircraftwar.R;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

/**
 * 排行榜 {@link android.widget.ListView} 的列表适配器，负责将 {@link RankEntry} 绑定到可复用的行视图中。
 * 本地排行榜传入删除回调以展示删除按钮；云排行榜传入 {@code null} 时自动隐藏删除按钮。
 */
public final class RankAdapter extends BaseAdapter {
    private final LayoutInflater inflater;
    private final Consumer<RankEntry> onDelete;
    private final NumberFormat scoreFormat = NumberFormat.getIntegerInstance();
    private final DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT,
            DateFormat.SHORT);
    private List<RankEntry> records = List.of();

    /**
     * 初始化布局填充器并保存删除按钮回调。
     *
     * @param context 列表所属页面的上下文
     * @param onDelete 点击某行删除按钮时的回调；传入 {@code null} 表示只读榜单，隐藏删除按钮
     */
    public RankAdapter(Context context, Consumer<RankEntry> onDelete) {
        inflater = LayoutInflater.from(context);
        this.onDelete = onDelete;
    }

    /**
     * 用新的排序结果替换当前展示的数据列表，并通知 {@link android.widget.ListView} 重新刷新界面。
     *
     * @param records 最新查询得到的成绩列表
     */
    public void replaceRecords(List<RankEntry> records) {
        this.records = records;
        notifyDataSetChanged();
    }

    /**
     * 返回当前排行榜中的记录总数。
     *
     * @return 列表行数
     */
    @Override
    public int getCount() {
        return records.size();
    }

    /**
     * 取出指定位置对应的成绩记录。
     *
     * @param position 从 {@code 0} 开始的列表行号
     * @return 该位置的 {@link RankEntry}
     */
    @Override
    public RankEntry getItem(int position) {
        return records.get(position);
    }

    /**
     * 返回指定位置记录的数据库行编号，供列表识别稳定行标识。
     *
     * @param position 从 {@code 0} 开始的列表行号
     * @return 对应记录的唯一编号
     */
    @Override
    public long getItemId(int position) {
        return getItem(position).id();
    }

    /**
     * 声明每条记录的 ID 在数据更新前后保持稳定。
     *
     * @return 始终返回 {@code true}
     */
    @Override
    public boolean hasStableIds() {
        return true;
    }

    /**
     * 由 {@link android.widget.ListView} 在展示或滚动到某一行时调用，复用或新建行视图并重新填充全部字段。
     *
     * @param position 当前行在列表中的下标（名次为 {@code position + 1}）
     * @param convertView 滑出屏幕可供复用的旧行视图，没有可复用视图时为 {@code null}
     * @param parent 所属列表容器
     * @return 已填入当前记录内容的行视图
     */
    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View row = convertView;
        if (row == null) {
            row = inflater.inflate(R.layout.row_rank, parent, false);
            row.setTag(new RowViews(
                    row.findViewById(R.id.row_position), row.findViewById(R.id.row_name),
                    row.findViewById(R.id.row_time), row.findViewById(R.id.row_score),
                    row.findViewById(R.id.row_delete)));
        }

        RowViews views = (RowViews) row.getTag();
        RankEntry entry = getItem(position);
        Context context = row.getContext();
        boolean isFirst = position == 0;
        row.setBackgroundResource(isFirst ? R.drawable.rank_leader : R.drawable.panel);
        views.position().setText(scoreFormat.format(position + 1));
        views.position().setTextColor(context.getColor(isFirst ? R.color.leader : R.color.accent));
        views.name().setText(entry.name());
        views.time().setText(dateFormat.format(new Date(entry.playedAt())));
        views.score().setText(scoreFormat.format(entry.score()));
        if (onDelete == null) {
            views.delete().setVisibility(View.GONE);
        } else {
            views.delete().setContentDescription(context.getString(R.string.delete_rank_accessible,
                    entry.name()));
            views.delete().setOnClickListener(view -> onDelete.accept(entry));
        }
        return row;
    }

    /**
     * 缓存在行视图 {@code tag} 中的子控件引用，避免复用视图时重复调用 {@code findViewById}。
     *
     * @param position 名次文本控件
     * @param name 玩家姓名文本控件
     * @param time 记录时间文本控件
     * @param score 得分文本控件
     * @param delete 删除按钮控件
     */
    private record RowViews(TextView position, TextView name, TextView time, TextView score,
                            Button delete) {
    }
}

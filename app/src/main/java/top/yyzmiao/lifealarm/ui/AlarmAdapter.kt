package top.yyzmiao.lifealarm.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import top.yyzmiao.lifealarm.core.AlarmItem
import top.yyzmiao.lifealarm.databinding.ItemAlarmBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmAdapter(
    private val onDone: (AlarmItem) -> Unit,
    private val onDelete: (AlarmItem) -> Unit
) : RecyclerView.Adapter<AlarmAdapter.VH>() {

    private var items: List<AlarmItem> = emptyList()
    private val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.CHINA)

    fun submitList(list: List<AlarmItem>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.binding.tvAlarmTime.text = fmt.format(Date(item.triggerAtMillis))
        holder.binding.tvAlarmTitle.text = item.title
        holder.binding.tvAlarmMeta.text = "来源: ${item.source} · 级别: ${item.level}"
        holder.binding.btnMarkDone.setOnClickListener { onDone(item) }
        holder.binding.btnDelete.setOnClickListener { onDelete(item) }
    }

    class VH(val binding: ItemAlarmBinding) : RecyclerView.ViewHolder(binding.root)
}

package com.vrp.downloader.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.vrp.downloader.R
import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.TaskSnapshot

class DownloadAdapter(
    private val onAction: (TaskSnapshot) -> Unit = {}
) : ListAdapter<TaskSnapshot, DownloadAdapter.ViewHolder>(TaskDiffCallback()) {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.dlName)
        val status: TextView = view.findViewById(R.id.dlStatus)
        val progress: ProgressBar = view.findViewById(R.id.dlProgress)
        val detail: TextView = view.findViewById(R.id.dlDetail)
        val cancelBtn: TextView = view.findViewById(R.id.dlCancelBtn)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_download, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val task = getItem(position)
        val icon = when (task.state) {
            DownloadTask.State.QUEUED -> "⏳"
            DownloadTask.State.DOWNLOADING -> "⬇️"
            DownloadTask.State.EXTRACTING -> "📦"
            DownloadTask.State.INSTALLING -> "📲"
            DownloadTask.State.DONE -> "✅"
            DownloadTask.State.FAILED -> "❌"
        }
        holder.name.text = "$icon ${task.game.name}"
        holder.status.text = when (task.state) {
            DownloadTask.State.QUEUED -> "排队中"
            DownloadTask.State.DOWNLOADING -> "下载中"
            DownloadTask.State.EXTRACTING -> "解压中"
            DownloadTask.State.INSTALLING -> "安装中"
            DownloadTask.State.DONE -> "完成"
            DownloadTask.State.FAILED -> "失败"
        }
        val ctx = holder.itemView.context
        holder.status.setTextColor(when (task.state) {
            DownloadTask.State.DONE -> ctx.getColor(R.color.status_done)
            DownloadTask.State.FAILED -> ctx.getColor(R.color.status_failed)
            else -> ctx.getColor(R.color.text_secondary)
        })
        holder.progress.progress = task.progress
        holder.detail.text = task.message

        if (TaskActionPolicy.showCancelAction(task.state)) {
            holder.cancelBtn.visibility = View.VISIBLE
            holder.cancelBtn.text = "取消"
            holder.cancelBtn.setOnClickListener { onAction(task) }
        } else {
            holder.cancelBtn.visibility = View.GONE
            holder.cancelBtn.setOnClickListener(null)
        }
    }
}

class TaskDiffCallback : DiffUtil.ItemCallback<TaskSnapshot>() {
    override fun areItemsTheSame(old: TaskSnapshot, new: TaskSnapshot) =
        old.game.packageName == new.game.packageName

    override fun areContentsTheSame(old: TaskSnapshot, new: TaskSnapshot) =
        old.state == new.state && old.progress == new.progress && old.message == new.message
}

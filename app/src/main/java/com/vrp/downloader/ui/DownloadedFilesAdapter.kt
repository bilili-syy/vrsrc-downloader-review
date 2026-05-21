package com.vrp.downloader.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.vrp.downloader.R
import com.vrp.downloader.download.DownloadedFilesManager
import com.vrp.downloader.download.DownloadedFolder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DownloadedFilesAdapter(
    private val onDelete: (DownloadedFolder) -> Unit = {}
) : ListAdapter<DownloadedFolder, DownloadedFilesAdapter.ViewHolder>(Diff()) {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.downloadedName)
        val meta: TextView = view.findViewById(R.id.downloadedMeta)
        val deleteBtn: TextView = view.findViewById(R.id.downloadedDeleteBtn)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_downloaded_folder, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val folder = getItem(position)
        holder.name.text = folder.name
        holder.meta.text = "${DownloadedFilesManager.formatBytes(folder.sizeBytes)} · ${dateFormat.format(Date(folder.lastModified))}"
        holder.deleteBtn.setOnClickListener { onDelete(folder) }
    }

    class Diff : DiffUtil.ItemCallback<DownloadedFolder>() {
        override fun areItemsTheSame(oldItem: DownloadedFolder, newItem: DownloadedFolder): Boolean {
            return oldItem.path == newItem.path
        }

        override fun areContentsTheSame(oldItem: DownloadedFolder, newItem: DownloadedFolder): Boolean {
            return oldItem == newItem
        }
    }
}

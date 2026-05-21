package com.vrp.downloader.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.vrp.downloader.R
import com.vrp.downloader.data.GameRepository
import com.vrp.downloader.data.VrpGame

/**
 * 游戏列表适配器 - 使用DiffUtil优化刷新性能
 */
class GameAdapter(
    private val repository: GameRepository,
    private val onClick: (VrpGame) -> Unit,
    private val onDownload: (VrpGame) -> Unit
) : ListAdapter<VrpGame, GameAdapter.ViewHolder>(GameDiffCallback()) {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.gameThumbnail)
        val name: TextView = view.findViewById(R.id.gameName)
        val pkg: TextView = view.findViewById(R.id.gamePkg)
        val meta: TextView = view.findViewById(R.id.gameMeta)
        val rating: TextView = view.findViewById(R.id.gameRating)
        val langBadge: TextView = view.findViewById(R.id.gameLangBadge)
        val langNoBadge: TextView = view.findViewById(R.id.gameLangNoBadge)
        val lang: TextView = view.findViewById(R.id.gameLang)
        val genre: TextView = view.findViewById(R.id.gameGenre)
        val dlBtn: TextView = view.findViewById(R.id.downloadBtn)
        val outdated: TextView? = view.findViewById(R.id.gameOutdated)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_game, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val game = getItem(position)
        val detail = repository.getDetail(game.packageName)
        val cnName = repository.getChineseName(game.name)
        val installed = repository.isInstalled(game.packageName)

        // Name
        if (cnName != null) {
            holder.name.text = cnName
            holder.pkg.text = "${game.name} · ${game.packageName}"
        } else {
            holder.name.text = game.name
            holder.pkg.text = game.packageName
        }

        // Meta
        holder.meta.text = buildString {
            append("v${game.versionCode}")
            if (game.sizeMB != "0") append(" · ${game.sizeMB}MB")
        }

        // Rating
        if (detail != null && detail.rating > 0) {
            holder.rating.text = "★ %.1f".format(detail.rating)
            holder.rating.visibility = View.VISIBLE
        } else {
            holder.rating.visibility = View.GONE
        }

        // Language badges
        if (detail != null && detail.supportsChinese) {
            holder.langBadge.visibility = View.VISIBLE
            holder.langNoBadge.visibility = View.GONE
        } else if (detail != null && detail.languages.isNotEmpty()) {
            holder.langBadge.visibility = View.GONE
            holder.langNoBadge.visibility = View.VISIBLE
        } else {
            holder.langBadge.visibility = View.GONE
            holder.langNoBadge.visibility = View.GONE
        }

        // Language count
        if (detail != null && detail.languages.size > 1) {
            holder.lang.visibility = View.VISIBLE
            holder.lang.text = "${detail.languages.size}种"
        } else {
            holder.lang.visibility = View.GONE
        }

        // Genre
        if (detail != null && detail.genres.isNotEmpty()) {
            holder.genre.visibility = View.VISIBLE
            holder.genre.text = detail.genres.joinToString(" · ")
        } else {
            holder.genre.visibility = View.GONE
        }

        // Thumbnail - 优先本地，fallback在线
        val localThumb = repository.getLocalThumbnail(game.packageName)
        if (localThumb != null) {
            holder.thumbnail.load(localThumb) {
                placeholder(R.drawable.ic_game_placeholder)
                error(R.drawable.ic_game_placeholder)
                crossfade(true)
            }
        } else {
            holder.thumbnail.load(game.displayThumbnail) {
                placeholder(R.drawable.ic_game_placeholder)
                error(R.drawable.ic_game_placeholder)
                crossfade(true)
            }
        }

        // Installed state
        if (installed) {
            holder.dlBtn.text = "已安装"
            holder.dlBtn.alpha = 0.5f
            holder.dlBtn.isEnabled = false
        } else {
            holder.dlBtn.text = "获取"
            holder.dlBtn.alpha = 1.0f
            holder.dlBtn.isEnabled = true
        }

        // Outdated badge
        if (game.isOutdated) {
            holder.outdated?.visibility = View.VISIBLE
        } else {
            holder.outdated?.visibility = View.GONE
        }

        // Click handlers
        holder.dlBtn.setOnClickListener { onDownload(game) }
        holder.itemView.setOnClickListener { onClick(game) }
    }
}

class GameDiffCallback : DiffUtil.ItemCallback<VrpGame>() {
    override fun areItemsTheSame(old: VrpGame, new: VrpGame) = old.packageName == new.packageName
    override fun areContentsTheSame(old: VrpGame, new: VrpGame) = old == new
}

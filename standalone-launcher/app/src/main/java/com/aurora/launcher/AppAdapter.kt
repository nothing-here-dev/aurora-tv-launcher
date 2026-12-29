package com.aurora.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val apps: List<LauncherApp>,
    private val wide: Boolean,
    private val onAppClicked: (LauncherApp) -> Unit,
    private val onAppLongClicked: (LauncherApp) -> Unit
) : RecyclerView.Adapter<AppAdapter.AppVH>() {

    class AppVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val banner: ImageView = itemView.findViewById(R.id.imgBanner)
        val icon: ImageView = itemView.findViewById(R.id.imgIcon)
        val label: TextView = itemView.findViewById(R.id.txtAppLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppVH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_tile, parent, false)
        view.layoutParams = view.layoutParams.apply {
            width = parent.resources.getDimensionPixelSize(
                if (wide) R.dimen.app_card_wide_width else R.dimen.app_card_width
            )
        }
        return AppVH(view)
    }

    override fun onBindViewHolder(holder: AppVH, position: Int) {
        val app = apps[position]
        if (app.banner != null) {
            holder.banner.visibility = View.VISIBLE
            holder.banner.setImageDrawable(app.banner)
            holder.icon.visibility = View.GONE
            holder.label.setBackgroundResource(R.drawable.bg_app_label_scrim)
            holder.label.visibility = View.VISIBLE
        } else {
            holder.banner.visibility = View.GONE
            holder.icon.visibility = View.VISIBLE
            holder.icon.setImageDrawable(app.icon)
            holder.label.setBackgroundResource(android.R.color.transparent)
            holder.label.visibility = View.VISIBLE
        }
        holder.label.text = app.label

        holder.itemView.setOnFocusChangeListener { view, hasFocus ->
            view.isSelected = hasFocus
            view.animate()
                .scaleX(if (hasFocus) 1.12f else 1f)
                .scaleY(if (hasFocus) 1.12f else 1f)
                .translationZ(if (hasFocus) 16f else 0f)
                .setDuration(180L)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
        }
        holder.itemView.setOnClickListener { onAppClicked(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClicked(app)
            true
        }
    }

    override fun getItemCount(): Int = apps.size
}

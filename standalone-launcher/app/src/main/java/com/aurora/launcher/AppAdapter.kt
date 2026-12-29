package com.aurora.launcher

import android.content.pm.ResolveInfo
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val apps: List<ResolveInfo>,
    private val onAppFocused: (String) -> Unit,
    private val onAppClicked: (ResolveInfo) -> Unit
) : RecyclerView.Adapter<AppAdapter.AppVH>() {

    class AppVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val imgBanner: ImageView = itemView.findViewById(R.id.imgBanner)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppVH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_card, parent, false)
        return AppVH(view)
    }

    override fun onBindViewHolder(holder: AppVH, position: Int) {
        val pm = holder.itemView.context.packageManager
        val info = apps[position]
        val label = info.loadLabel(pm).toString()

        val banner = info.activityInfo.loadBanner(pm) ?: info.loadIcon(pm)
        holder.imgBanner.setImageDrawable(banner)

        holder.itemView.setOnFocusChangeListener { v, hasFocus ->
            v.applyTvOSFocus(hasFocus, 1.12f)
            if (hasFocus) onAppFocused(label)
        }

        holder.itemView.setOnClickListener {
            onAppClicked(info)
        }
    }

    override fun getItemCount(): Int = apps.size
}

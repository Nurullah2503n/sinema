package com.shsinema.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class MovieAdapter(
    private var items: List<MovieItem>,
    private val onClick: (MovieItem) -> Unit
) : RecyclerView.Adapter<MovieAdapter.MovieViewHolder>() {

    class MovieViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivPoster: ImageView = view.findViewById(R.id.ivPoster)
        val tvTitle: TextView = view.findViewById(R.id.tvMovieTitle)
        val tvCategory: TextView = view.findViewById(R.id.tvCategoryBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MovieViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_movie, parent, false)
        return MovieViewHolder(view)
    }

    override fun onBindViewHolder(holder: MovieViewHolder, position: Int) {
        val movie = items[position]
        holder.tvTitle.text = movie.title
        holder.tvCategory.text = movie.category

        if (movie.logoUrl.isNotEmpty()) {
            Glide.with(holder.itemView.context)
                .load(movie.logoUrl)
                .placeholder(R.drawable.sh_sinema_logo)
                .error(R.drawable.sh_sinema_logo)
                .into(holder.ivPoster)
        } else {
            holder.ivPoster.setImageResource(R.drawable.sh_sinema_logo)
        }

        holder.itemView.setOnClickListener { onClick(movie) }
    }

    override fun getItemCount(): Int = items.size

    fun updateList(newList: List<MovieItem>) {
        items = newList
        notifyDataSetChanged()
    }
}

package com.shsinema.app

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var rvMovies: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvMovieCount: TextView
    private lateinit var chipGroupCategories: ChipGroup
    private lateinit var etSearch: EditText

    private var allMovies: List<MovieItem> = emptyList()
    private var selectedCategory: String = "Tümü"
    private lateinit var adapter: MovieAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvMovies = findViewById(R.id.rvMovies)
        progressBar = findViewById(R.id.progressBar)
        tvMovieCount = findViewById(R.id.tvMovieCount)
        chipGroupCategories = findViewById(R.id.chipGroupCategories)
        etSearch = findViewById(R.id.etSearch)

        val spanCount = if (resources.configuration.screenWidthDp >= 720) 5 else 3
        rvMovies.layoutManager = GridLayoutManager(this, spanCount)

        adapter = MovieAdapter(emptyList()) { movie ->
            val intent = Intent(this, PlayerActivity::class.java).apply {
                putExtra("MOVIE_TITLE", movie.title)
                putExtra("STREAM_URL", movie.streamUrl)
            }
            startActivity(intent)
        }
        rvMovies.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = filterMovies()
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        loadCatalog()
    }

    private fun loadCatalog() {
        lifecycleScope.launch {
            try {
                val movies = withContext(Dispatchers.IO) { M3uParser.fetchMovies() }
                allMovies = movies
                progressBar.visibility = View.GONE
                tvMovieCount.text = "Toplam ${movies.size} Film"
                setupCategoryChips(movies)
                adapter.updateList(movies)
            } catch (e: Exception) {
                progressBar.visibility = View.GONE
                tvMovieCount.text = "Bağlantı hatası!"
                Toast.makeText(this@MainActivity, "Katalog çekilemedi: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setupCategoryChips(movies: List<MovieItem>) {
        chipGroupCategories.removeAllViews()
        val categories = listOf("Tümü") + movies.map { it.category }.distinct()

        for (cat in categories) {
            val chip = Chip(this).apply {
                text = cat
                isCheckable = true
                isChecked = (cat == "Tümü")
                setTextColor(Color.WHITE)
                chipBackgroundColor = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.parseColor("#D4AF37"), Color.parseColor("#22222A"))
                )
                setOnClickListener {
                    selectedCategory = cat
                    filterMovies()
                }
            }
            chipGroupCategories.addView(chip)
        }
    }

    private fun filterMovies() {
        val query = etSearch.text.toString().trim().lowercase()
        val filtered = allMovies.filter { movie ->
            val matchesCat = (selectedCategory == "Tümü" || movie.category == selectedCategory)
            val matchesQuery = (query.isEmpty() || movie.title.lowercase().contains(query))
            matchesCat && matchesQuery
        }
        tvMovieCount.text = "${filtered.size} Film listeleniyor"
        adapter.updateList(filtered)
    }
}

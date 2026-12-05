package com.shsinema.app

data class Movie(
    val id: Int,
    val title: String,
    val url: String,
    val logo: String?,
    val group: String,
    val userAgent: String? = null,
    val referer: String? = null,
)

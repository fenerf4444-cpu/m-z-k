package com.example.domain.provider

import com.example.domain.model.Track

/**
 * Spotube & Nuclear-inspired MetadataProvider abstraction.
 * Responsible solely for discovering tracks, regional charts, and search results,
 * completely decoupled from audio stream resolution.
 */
interface MetadataProvider {
    val id: String
    val displayName: String
    val description: String

    suspend fun searchTracks(query: String, limit: Int = 25): List<Track>
    suspend fun getFeaturedTurkish(limit: Int = 20): List<Track>
    suspend fun getFeaturedGlobal(limit: Int = 20): List<Track>
    suspend fun getByGenre(genreQuery: String, countryCode: String, limit: Int = 20): List<Track>
}

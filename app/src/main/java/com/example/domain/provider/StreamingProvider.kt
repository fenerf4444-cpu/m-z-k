package com.example.domain.provider

import com.example.domain.model.ResolvedStream
import com.example.domain.model.Track

/**
 * Spotube & Nuclear-inspired StreamingProvider abstraction.
 * Resolves a playable stream URL or local URI for a given Track metadata item.
 */
interface StreamingProvider {
    val id: String
    val displayName: String

    fun canResolve(track: Track): Boolean
    suspend fun resolveStream(track: Track): ResolvedStream?
}

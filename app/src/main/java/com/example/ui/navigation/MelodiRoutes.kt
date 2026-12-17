package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object FavoritesRoute

@Serializable
data object LibraryRoute

@Serializable
data object ProvidersRoute

@Serializable
data class PlaylistDetailRoute(
    val playlistId: String
)

@Serializable
data class GenreDetailRoute(
    val title: String,
    val query: String,
    val countryCode: String,
    val accentHex: Long
)

@Serializable
data class RemoteCollectionRoute(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val typeName: String,
    val region: String,
    val accentHex: Long
)

package com.example.data.provider

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.example.domain.model.ResolvedStream
import com.example.domain.model.SourceType
import com.example.domain.model.Track
import com.example.domain.provider.StreamingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Play-Policy compliant local audio scanner using Storage Access Framework (SAF).
 * Never requires READ_EXTERNAL_STORAGE or READ_MEDIA_AUDIO broad permissions.
 */
class LocalSafScanner(private val context: Context) : StreamingProvider {

    override val id: String = "local_saf"
    override val displayName: String = "Cihaz Kütüphanesi (SAF)"

    private val audioExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav")

    override fun canResolve(track: Track): Boolean {
        return track.sourceType == SourceType.LOCAL_SAF && !track.streamUrl.isNullOrBlank()
    }

    override suspend fun resolveStream(track: Track): ResolvedStream? {
        val uri = track.streamUrl ?: return null
        return ResolvedStream(
            url = uri,
            qualityLabel = "Yerel Dosya",
            format = "local",
            isPreviewOnly = false
        )
    }

    suspend fun scanFolderTree(treeUri: Uri): List<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val tracks = mutableListOf<Track>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        scanDirectoryRecursive(treeUri, rootDocId, tracks, depth = 0)
        tracks
    }

    suspend fun scanSingleFiles(uris: List<Uri>): List<Track> = withContext(Dispatchers.IO) {
        uris.mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            extractTrackFromUri(uri, fallbackName = uri.lastPathSegment ?: "Yerel Şarkı")
        }
    }

    private fun scanDirectoryRecursive(
        treeUri: Uri,
        documentId: String,
        out: MutableList<Track>,
        depth: Int
    ) {
        if (depth > 4 || out.size >= 300) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val childId = cursor.getString(idCol)
                val name = cursor.getString(nameCol) ?: "Audio"
                val mime = cursor.getString(mimeCol) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    scanDirectoryRecursive(treeUri, childId, out, depth + 1)
                } else {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (mime.startsWith("audio/") || ext in audioExtensions) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        extractTrackFromUri(docUri, name)?.let { out.add(it) }
                    }
                }
            }
        }
    }

    private fun extractTrackFromUri(uri: Uri, fallbackName: String): Track? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val rawTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val rawArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val rawAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val rawGenre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val stableId = "local_${sha1(uri.toString()).take(12)}"
            val coverPath = retriever.embeddedPicture?.let { bytes ->
                saveEmbeddedCover(stableId, bytes)
            }

            Track(
                id = stableId,
                title = rawTitle?.takeIf { it.isNotBlank() }
                    ?: fallbackName.substringBeforeLast('.'),
                artist = rawArtist?.takeIf { it.isNotBlank() } ?: "Yerel Sanatçı",
                album = rawAlbum ?: "Cihaz Kütüphanesi",
                genre = rawGenre ?: "Yerel",
                region = "LOCAL",
                durationMs = duration,
                coverUrl = coverPath,
                streamUrl = uri.toString(),
                providerId = id,
                sourceType = SourceType.LOCAL_SAF,
                isFullStream = true
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveEmbeddedCover(trackId: String, bytes: ByteArray): String? {
        return runCatching {
            val dir = File(context.cacheDir, "local_covers").apply { mkdirs() }
            val file = File(dir, "$trackId.jpg")
            if (!file.exists()) {
                FileOutputStream(file).use { it.write(bytes) }
            }
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    private fun sha1(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

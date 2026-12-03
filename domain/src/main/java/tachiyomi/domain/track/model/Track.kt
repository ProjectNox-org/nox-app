package tachiyomi.domain.track.model

import tachiyomi.domain.merge.model.ContentType
import java.io.Serializable

data class Track(
    val id: Long,
    val mangaId: Long,
    val trackerId: Long,
    val remoteId: Long,
    val libraryId: Long?,
    val title: String,
    val lastChapterRead: Double,
    val totalChapters: Long,
    val status: Long,
    val score: Double,
    val remoteUrl: String,
    val startDate: Long,
    val finishDate: Long,
    val private: Boolean,
    /** Media type of the tracked entry: manga, novel or anime. */
    val mediaType: ContentType = ContentType.MANGA,
) : Serializable

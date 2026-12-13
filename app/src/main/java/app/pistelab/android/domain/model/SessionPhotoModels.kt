package app.pistelab.android.domain.model

import kotlinx.serialization.Serializable

enum class PhotoPinMatchSource {
    EXIF_GPS,
    TRACK_TIMESTAMP
}

@Serializable
data class SessionPhotoPin(
    val id: String,
    val contentUri: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val takenAtEpochMs: Long? = null,
    val matchSource: PhotoPinMatchSource = PhotoPinMatchSource.EXIF_GPS
)

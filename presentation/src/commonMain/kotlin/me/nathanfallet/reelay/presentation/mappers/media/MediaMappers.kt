package me.nathanfallet.reelay.presentation.mappers.media

import me.nathanfallet.reelay.api.responses.media.MediaResponse
import me.nathanfallet.reelay.api.responses.media.UploadMediaResponse
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.usecases.media.UploadedMedia

fun MediaAsset.toMediaResponse() = MediaResponse(
    id = id,
    kind = kind.name,
    fileName = fileName,
    contentType = contentType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    durationSeconds = durationSeconds,
    width = width,
    height = height,
    createdAt = createdAt,
)

fun UploadedMedia.toUploadMediaResponse() = UploadMediaResponse(asset.toMediaResponse(), duplicate)

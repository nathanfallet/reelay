package me.nathanfallet.reelay.domain.usecases.media

/** Imports a media from a URL (downloaded) or from a path on the machine reelay runs on. */
interface ImportMediaUseCase {

    suspend fun fromUrl(url: String): UploadedMedia

    suspend fun fromPath(path: String): UploadedMedia

}

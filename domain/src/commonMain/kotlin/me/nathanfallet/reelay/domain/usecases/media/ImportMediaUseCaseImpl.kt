package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.services.MediaSources

class ImportMediaUseCaseImpl(
    private val mediaSources: MediaSources,
    private val uploadMediaUseCase: UploadMediaUseCase,
) : ImportMediaUseCase {

    override suspend fun fromUrl(url: String) = uploadMediaUseCase(mediaSources.fromUrl(url))

    override suspend fun fromPath(path: String) = uploadMediaUseCase(mediaSources.fromPath(path))

}

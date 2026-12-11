package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.InvalidPostException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import me.nathanfallet.reelay.domain.models.publications.CadenceViolationException
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.usecases.publications.CheckCadenceUseCase
import kotlin.time.Instant

/** An account a post goes to, with the adapter that will publish it there. */
data class PostTarget(val account: Account, val adapter: PlatformAdapter)

/**
 * The checks shared by every use case that schedules a post: the media exist and make a publishable
 * post, each target account can take it (capabilities and platform limits), and the cadence allows it.
 * Everything wrong is reported at once, so an agent can fix it in one go.
 */
class PostPlanner(
    private val mediaAssetsRepository: MediaAssetsRepository,
    private val accountsRepository: AccountsRepository,
    private val platformAdapters: PlatformAdapters,
    private val checkCadenceUseCase: CheckCadenceUseCase,
) {

    /** The post's media, in order, after checking they make a reel or a carousel. */
    suspend fun media(payload: PostPayload): List<MediaAsset> {
        val problems = mutableListOf<String>()
        if (payload.mediaIds.isEmpty()) throw InvalidPostException(listOf("A post needs at least one media."))
        if (payload.mediaIds.distinct().size != payload.mediaIds.size) problems += "A media appears twice in the post."
        val found = mediaAssetsRepository.getAll(payload.mediaIds).associateBy { it.id }
        val missing = payload.mediaIds.filter { it !in found }
        if (missing.isNotEmpty()) problems += "Unknown media: ${missing.joinToString(", ")}."
        payload.coverMediaId?.let { cover ->
            val asset = mediaAssetsRepository.get(cover)
            if (asset == null) problems += "Unknown cover media: $cover."
            else if (asset.kind != MediaKind.IMAGE) problems += "The cover must be an image."
        }
        val media = payload.mediaIds.mapNotNull { found[it] }
        if (media.size == 1 && media.single().kind != MediaKind.VIDEO) {
            problems += "A single media must be a video; several media make a carousel."
        }
        if (media.size > 1 && payload.options.trialReel != null) {
            problems += "Only a single video can be a trial reel, not a carousel."
        }
        if (problems.isNotEmpty()) throw InvalidPostException(problems)
        return media
    }

    /** The target accounts, after checking each one can publish [post] made of [media]. */
    suspend fun targets(accountIds: List<Long>, post: Post, media: List<MediaAsset>): List<PostTarget> {
        val problems = mutableListOf<String>()
        val targets = accountIds.distinct().mapNotNull { id ->
            val account = accountsRepository.get(id)
            if (account == null) {
                problems += "Unknown account: $id."
                return@mapNotNull null
            }
            if (account.status == AccountStatus.DISABLED) {
                problems += "@${account.username} is disabled."
                return@mapNotNull null
            }
            val adapter = try {
                platformAdapters.require(account.platform, platformAdapters.publishCapability(account.platform, media))
            } catch (e: PlatformException) {
                problems += "@${account.username}: ${e.message}"
                return@mapNotNull null
            }
            adapter.validate(post, media).forEach { problems += "@${account.username} (${account.platform.label}): $it" }
            PostTarget(account, adapter)
        }
        if (problems.isNotEmpty()) throw InvalidPostException(problems)
        return targets
    }

    /**
     * Checks the cadence of every target at [at], ignoring [ignorePublicationIds] (the post's own
     * publications, when it is moved). Throws with every refusal when one account does not fit.
     */
    suspend fun checkCadence(targets: List<PostTarget>, at: Instant, ignorePublicationIds: Set<Long> = emptySet()) {
        val refused: List<CadenceVerdict> = targets
            .map { checkCadenceUseCase(it.account.id, at, ignorePublicationIds) }
            .filter { !it.allowed }
        if (refused.isNotEmpty()) throw CadenceViolationException(refused)
    }

}

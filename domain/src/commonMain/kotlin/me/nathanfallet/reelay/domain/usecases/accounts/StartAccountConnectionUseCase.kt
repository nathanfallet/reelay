package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.platforms.Platform

/**
 * Starts connecting an account of [platform]: returns the platform's authorization URL to send the
 * browser to. [redirectUri] is reelay's callback, as registered in the platform's app settings.
 */
interface StartAccountConnectionUseCase {

    suspend operator fun invoke(platform: Platform, redirectUri: String): String

}

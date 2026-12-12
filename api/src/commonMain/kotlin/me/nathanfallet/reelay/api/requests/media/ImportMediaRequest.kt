package me.nathanfallet.reelay.api.requests.media

import kotlinx.serialization.Serializable

/**
 * A media to import: exactly one of [url] (downloaded by reelay), [path] (a file on the machine reelay
 * runs on) or [base64] (the bytes, with [fileName] and [contentType]).
 */
@Serializable
data class ImportMediaRequest(
    val url: String? = null,
    val path: String? = null,
    val base64: String? = null,
    val fileName: String? = null,
    val contentType: String? = null,
)

package me.nathanfallet.reelay.presentation.mappers.posts

import me.nathanfallet.reelay.api.responses.posts.DeliveryResponse
import me.nathanfallet.reelay.api.responses.posts.DeliverySummaryResponse
import me.nathanfallet.reelay.api.responses.posts.PostResponse
import me.nathanfallet.reelay.api.responses.posts.TriggerResponse
import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationResponse

fun PostDetail.toPostResponse() = PostResponse(
    id = post.id,
    title = post.title,
    caption = post.caption,
    hashtags = post.hashtags,
    mediaIds = post.mediaIds,
    coverMediaId = post.coverMediaId,
    thumbOffsetMs = post.thumbOffsetMs,
    aiGenerated = post.options.aiGenerated,
    trialReel = post.options.trialReel?.name,
    shareToFeed = post.options.shareToFeed,
    scheduledAt = post.scheduledAt,
    status = status.name,
    publications = publications.map { it.toPublicationResponse() },
    createdAt = post.createdAt,
    updatedAt = post.updatedAt,
)

fun CommentTrigger.toTriggerResponse() = TriggerResponse(id, postId, keyword, dmMessage, publicReply, active, createdAt)

fun TriggerDelivery.toDeliveryResponse() = DeliveryResponse(
    id = id,
    triggerId = triggerId,
    postId = postId,
    publicationId = publicationId,
    commentId = commentId,
    recipientUsername = recipientUsername,
    dmStatus = dmStatus.name,
    dmError = dmError,
    publicReplyStatus = publicReplyStatus?.name,
    publicReplyError = publicReplyError,
    createdAt = createdAt,
    dmSeenAt = dmSeenAt,
    dmMessageId = dmMessageId,
)

fun DeliverySummary.toResponse() = DeliverySummaryResponse(sent, failed, pending, seen)

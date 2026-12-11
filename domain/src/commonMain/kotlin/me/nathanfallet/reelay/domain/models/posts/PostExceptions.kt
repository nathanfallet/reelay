package me.nathanfallet.reelay.domain.models.posts

/** A post that cannot be published as asked: each problem in plain words. */
class InvalidPostException(val problems: List<String>) : IllegalArgumentException(problems.joinToString(" "))

/** A change that is no longer possible, because the post is already (being) published. */
class PostLockedException(message: String) : IllegalStateException(message)

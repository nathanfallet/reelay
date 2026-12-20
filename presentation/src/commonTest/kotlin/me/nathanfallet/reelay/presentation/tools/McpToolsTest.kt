package me.nathanfallet.reelay.presentation.tools

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.server.ClientConnection
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import me.nathanfallet.reelay.domain.models.comments.CommentDetail
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import me.nathanfallet.reelay.domain.models.publications.CadenceViolationException
import me.nathanfallet.reelay.presentation.config.mcpServer
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.accounts.AccountsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.alerts.AlertsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.comments.CommentsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import kotlin.test.*
import kotlin.time.Duration.Companion.hours

class McpToolsTest {

    private val accounts = AccountsRoutesDependencies(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
    private val media = MediaRoutesDependencies(mockk(), mockk(), mockk(), mockk(), mockk())
    private val posts = PostsRoutesDependencies(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
    private val publications = PublicationsRoutesDependencies(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
    private val comments = CommentsRoutesDependencies(mockk(), mockk(), mockk(), mockk())
    private val alerts = AlertsRoutesDependencies(mockk(), mockk())
    private val settings = SettingsRoutesDependencies(mockk(), mockk())
    private val watch = me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies(
        mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
    )

    private val server: Server = mcpServer(settings, accounts, media, posts, publications, comments, alerts, watch)

    private suspend fun call(name: String, arguments: JsonObject = buildJsonObject { }): CallToolResult {
        val registered = server.tools[name] ?: fail("No tool named $name")
        return registered.handler(mockk<ClientConnection>(), CallToolRequest(CallToolRequestParams(name, arguments)))
    }

    private fun CallToolResult.text() = content.filterIsInstance<TextContent>().joinToString("") { it.text }

    @Test
    fun `the catalog covers every surface`() {
        val expected = setOf(
            "list_platforms", "list_accounts", "set_account_cadence", "check_cadence", "import_published_posts", "get_account_history",
            "upload_media", "list_media", "delete_media",
            "create_post", "update_post", "cancel_post", "delete_post", "get_post", "list_posts",
            "retry_publication", "register_manual_publication",
            "list_publications", "get_publication_metrics", "refresh_metrics", "top_posts", "compare_publications",
            "get_accounts_overview", "list_post_stats", "get_views_curve",
            "list_comments", "poll_comments", "list_unanswered_comments", "reply_to_comment", "ignore_comment",
            "create_comment_trigger", "list_comment_triggers", "set_comment_trigger_active", "delete_comment_trigger", "get_dm_log",
            "list_alerts", "acknowledge_alert", "get_settings",
            "follow_account", "unfollow_account", "list_followed_accounts", "account_snapshot", "find_outliers", "get_video",
        )
        assertEquals(emptySet(), expected - server.tools.keys)
    }

    @Test
    fun `create_post schedules through the use case`() = runTest {
        val at = Fixtures.now + 2.hours
        coEvery { posts.createPostUseCase(any(), listOf(1)) } returns Fixtures.detail

        val result = call("create_post", buildJsonObject {
            put("caption", "Three tips")
            putJsonArray("mediaIds") { add(5) }
            putJsonArray("accountIds") { add(1) }
            put("scheduledAt", at.toString())
        })

        assertNotEquals(true, result.isError)
        coVerify { posts.createPostUseCase(PostPayload(caption = "Three tips", mediaIds = listOf(5), scheduledAt = at), listOf(1)) }
        assertEquals(10, Json.parseToJsonElement(result.text()).jsonObject["id"]?.jsonPrimitive?.int)
    }

    @Test
    fun `a cadence refusal comes back as a readable tool error`() = runTest {
        val verdict = CadenceVerdict(
            1, "creator", Fixtures.now, CadenceRule(4, 90), false,
            listOf("Only 30 minutes after the previous post (the minimum is 90)."), Fixtures.now + 1.hours,
        )
        coEvery { posts.createPostUseCase(any(), any()) } throws CadenceViolationException(listOf(verdict))

        val result = call("create_post", buildJsonObject {
            put("caption", "x")
            putJsonArray("mediaIds") { add(5) }
            putJsonArray("accountIds") { add(1) }
        })

        assertEquals(true, result.isError)
        assertContains(result.text(), "the minimum is 90")
    }

    @Test
    fun `a missing argument is a tool error`() = runTest {
        val result = call("get_post")

        assertEquals(true, result.isError)
        assertContains(result.text(), "postId")
    }

    @Test
    fun `list_unanswered_comments asks for unanswered ones only`() = runTest {
        coEvery { comments.listCommentsUseCase(null, null, setOf(CommentReplyState.UNANSWERED), 50, 0) } returns
                listOf(CommentDetail(Fixtures.comment, emptyList()))

        val result = call("list_unanswered_comments")

        assertNotEquals(true, result.isError)
        assertContains(result.text(), "GUIDE please")
    }

    @Test
    fun `an unexpected failure does not leak its details`() = runTest {
        coEvery { alerts.listAlertsUseCase(any(), any(), any()) } throws RuntimeException("jdbc:mysql://secret-host")

        val result = call("list_alerts")

        assertEquals(true, result.isError)
        assertFalse("secret-host" in result.text())
    }
}

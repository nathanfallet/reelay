package me.nathanfallet.reelay.presentation.views

/** The shell data every page needs. [activeNav] highlights the current nav item. */
data class LayoutView(
    val title: String,
    val activeNav: String,
)

/** The login form shown when an access token protects the instance. */
data class LoginView(
    val layout: LayoutView,
    val next: String,
    val error: Boolean,
)

/** The Settings page: every runtime setting by group, and the redirect URIs to register. */
data class SettingsView(
    val layout: LayoutView,
    val groups: List<SettingGroupView>,
    val redirectUris: List<RedirectUriView>,
    val saved: Boolean,
    val error: String?,
)

data class SettingGroupView(
    val label: String,
    val description: String,
    val settings: List<SettingFieldView>,
)

/** One setting field, pre-formatted so the template stays logic-free. A secret never carries its value. */
data class SettingFieldView(
    val key: String,
    val label: String,
    val description: String,
    val secret: Boolean,
    val stored: Boolean, // not `isSet`: FreeMarker would see the Kotlin getter as a property named `set`
    val value: String,
    val placeholder: String,
)

data class RedirectUriView(
    val platform: String,
    val uri: String,
)

/** The MCP connection guide. [tools] is generated live from the registered MCP tools. */
data class McpGuideView(
    val layout: LayoutView,
    val mcpUrl: String,
    val authLabel: String,
    val claudeCodeCommand: String,
    val desktopConfig: String,
    val tools: List<ToolInfoView>,
)

data class ToolInfoView(
    val name: String,
    val description: String,
)

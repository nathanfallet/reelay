<#import "layout.ftl" as l>
<@l.page view.layout>
<section class="page-head">
    <h1>Connect reelay to Claude</h1>
    <p class="lede">reelay exposes an <strong>MCP</strong> server: an agent can list your accounts, upload media,
        create and schedule posts, read their stats, answer comments and watch for throttled accounts.</p>
</section>

<div class="card mcp-endpoint">
    <div class="card-head">MCP endpoint <span class="chip">Streamable HTTP · ${view.authLabel}</span></div>
    <div class="code-row"><code class="code">${view.mcpUrl}</code></div>
</div>

<div class="steps">
    <div class="card step">
        <div class="step-num">1</div>
        <div class="step-body">
            <h2>Claude Code (CLI)</h2>
            <p class="muted">One command adds the server:</p>
            <pre class="code block">${view.claudeCodeCommand}</pre>
        </div>
    </div>

    <div class="card step">
        <div class="step-num">2</div>
        <div class="step-body">
            <h2>Claude Desktop</h2>
            <p class="muted">Add this entry to <code>claude_desktop_config.json</code>, then restart:</p>
            <pre class="code block">${view.desktopConfig}</pre>
        </div>
    </div>
</div>

<div class="card">
    <div class="card-head">Available tools <span class="chip">${view.tools?size} · live</span></div>
    <table class="kw-table">
        <thead><tr><th>Tool</th><th>What it does</th></tr></thead>
        <tbody>
        <#list view.tools as t>
            <tr>
                <td class="term mono-sm">${t.name}</td>
                <td class="muted">${t.description}</td>
            </tr>
        </#list>
        </tbody>
    </table>
</div>
</@l.page>

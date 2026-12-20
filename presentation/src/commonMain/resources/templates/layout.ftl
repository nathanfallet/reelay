<#macro page layout>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>${layout.title} · reelay</title>
    <link rel="stylesheet" href="/css/reelay.css">
</head>
<body>
<header class="topbar">
    <a class="brand" href="/">
        <span class="reel" aria-hidden="true"></span>
        <span class="brand-name">reelay</span>
        <span class="brand-tag">short-video relay</span>
    </a>
    <nav class="nav">
        <a href="/"<#if layout.activeNav == "overview"> class="active"</#if>>Overview</a>
        <a href="/stats"<#if layout.activeNav == "stats"> class="active"</#if>>Stats</a>
        <a href="/watch"<#if layout.activeNav == "watch"> class="active"</#if>>Watch</a>
        <a href="/posts"<#if layout.activeNav == "posts"> class="active"</#if>>Posts</a>
        <a href="/accounts"<#if layout.activeNav == "accounts"> class="active"</#if>>Accounts</a>
        <a href="/comments"<#if layout.activeNav == "comments"> class="active"</#if>>Comments</a>
        <a href="/alerts"<#if layout.activeNav == "alerts"> class="active"</#if>>Alerts</a>
        <a href="/settings"<#if layout.activeNav == "settings"> class="active"</#if>>Settings</a>
        <a href="/mcp-guide" class="nav-cta<#if layout.activeNav == "mcp"> active</#if>">Connect to Claude</a>
    </nav>
</header>
<main class="container">
    <#nested>
</main>
<footer class="footer">reelay · self-hosted</footer>
<script src="/js/table.js"></script>
<script src="/js/chart.js"></script>
</body>
</html>
</#macro>

<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <h1>Posts</h1>
        <p class="lede">Every post, whatever created it (this dashboard, the API or an agent through MCP).</p>
        <div class="head-actions">
            <a class="btn" href="/posts/new">New post</a>
        </div>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <div class="card">
        <#if (view.posts?size > 0)>
            <table class="kw-table js-table">
                <thead>
                <tr>
                    <th>Post</th>
                    <th class="filter">Status</th>
                    <th class="filter">Platforms</th>
                    <th class="num">Media</th>
                    <th class="col-when">When</th>
                </tr>
                </thead>
                <tbody>
                <#list view.posts as p>
                    <tr>
                        <td class="term"><a class="row-link" href="/posts/${p.id}">${p.label}</a></td>
                        <td><span class="pill ${p.statusClass}">${p.status}</span></td>
                        <td>${p.platforms}</td>
                        <td class="num">${p.mediaCount}</td>
                        <td class="col-when muted" data-sort="${p.timeSort}">${p.time}</td>
                    </tr>
                </#list>
                </tbody>
            </table>
        <#else>
            <div class="empty">
                <p class="empty-title">No post yet</p>
                <p class="muted">Create one here, or let your agent do it through the MCP server.</p>
            </div>
        </#if>
    </div>
</@l.page>

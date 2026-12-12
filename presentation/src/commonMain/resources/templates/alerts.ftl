<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <h1>Alerts</h1>
        <p class="lede">Possible throttling (very few views at H+2, or a streak of posts far below the account's
            median), failed publications and accounts to reconnect.</p>
        <div class="head-actions">
            <#if view.showAll><a class="btn btn-ghost" href="/alerts">Open only</a><#else><a class="btn btn-ghost" href="/alerts?all=1">Show acknowledged too</a></#if>
        </div>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <div class="card">
        <#if (view.alerts?size > 0)>
            <table class="kw-table js-table">
                <thead><tr><th class="col-when">When</th><th class="filter">Kind</th><th>Message</th><th class="filter">Account</th><th class="nosort"></th></tr></thead>
                <tbody><#list view.alerts as a><@m.alertRow a /></#list></tbody>
            </table>
        <#else>
            <div class="empty"><p class="empty-title">No alert</p><p class="muted">All quiet.</p></div>
        </#if>
    </div>
</@l.page>

<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <h1>Overview</h1>
        <p class="lede">What is coming, what performs, and what needs a human.</p>
        <div class="head-actions">
            <a class="btn" href="/posts/new">New post</a>
        </div>
    </section>

    <#if !view.hasAccounts>
        <div class="notice">No account connected yet. Set your platform app credentials on the
            <a href="/settings">Settings</a> page, then connect an account on the <a href="/accounts">Accounts</a> page.</div>
    </#if>

    <div class="stat-grid stat-grid-4">
        <#list view.stats as s>
            <a class="card stat" href="${s.href}">
                <div class="stat-title">${s.title}</div>
                <div class="stat-big mono">${s.value}</div>
                <div class="muted">${s.hint}</div>
            </a>
        </#list>
    </div>

    <div class="detail-grid">
        <div class="stack">
            <div class="card">
                <div class="card-head"><span class="grow">Upcoming publications</span><a href="/posts">all posts →</a></div>
                <#if (view.upcoming?size > 0)>
                    <@m.publicationTable rows=view.upcoming showPost=true showMetrics=false />
                <#else>
                    <div class="empty"><p class="empty-title">Nothing scheduled</p>
                        <p class="muted">Schedule a post from here or ask your agent (create_post).</p></div>
                </#if>
            </div>
            <div class="card">
                <div class="card-head"><span class="grow">Top posts · last 7 days</span></div>
                <#if (view.top?size > 0)>
                    <@m.publicationTable rows=view.top showPost=true showMetrics=true />
                <#else>
                    <div class="empty"><p class="empty-title">No metrics yet</p>
                        <p class="muted">Readings start one hour after a post goes live.</p></div>
                </#if>
            </div>
        </div>
        <div class="stack">
            <div class="card">
                <div class="card-head"><span class="grow">Open alerts</span><a href="/alerts">all →</a></div>
                <#if (view.alerts?size > 0)>
                    <table class="kw-table"><tbody>
                    <#list view.alerts as a><@m.alertRow a /></#list>
                    </tbody></table>
                <#else>
                    <div class="empty"><p class="muted">No open alert.</p></div>
                </#if>
            </div>
            <div class="card">
                <div class="card-head"><span class="grow">Unanswered comments</span><a href="/comments">inbox →</a></div>
                <#if (view.comments?size > 0)>
                    <#list view.comments as c><@m.comment c "/" /></#list>
                <#else>
                    <div class="empty"><p class="muted">Inbox zero.</p></div>
                </#if>
            </div>
        </div>
    </div>
</@l.page>

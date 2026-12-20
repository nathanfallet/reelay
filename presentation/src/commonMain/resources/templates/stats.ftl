<#import "layout.ftl" as l>
<@l.page view.layout>
    <section class="page-head">
        <h1>Stats</h1>
        <p class="lede">Each account at a glance, then every live post against its account's usual at the same age
            (the median of its 10 previous posts). Views gained per day are read between two readings, in UTC days.</p>
    </section>

    <#if (view.accounts?size > 0)>
        <div class="stat-grid stat-grid-4">
            <#list view.accounts as a>
                <div class="card stat">
                    <div class="stat-title">@${a.username} <span class="muted">· ${a.platform}</span></div>
                    <div class="stat-big mono">${a.followers}</div>
                    <div class="muted">followers<#if a.followersGained7d??> · ${a.followersGained7d} in 7 days</#if></div>
                    <div class="muted">today ${a.today} views · yesterday ${a.yesterday}</div>
                    <div class="muted">median at 24 h ${a.medianViews24h} · ×3 and more: ${a.outliers} (30 days)</div>
                </div>
            </#list>
        </div>
    </#if>

    <#if view.viewsChartJson??>
        <div class="card chart-card">
            <div class="card-head chart-head"><span>Views gained per day</span><div class="chart-controls"></div></div>
            <div class="rank-chart" data-chart="${view.viewsChartJson}"></div>
        </div>
    </#if>
    <#if view.followersChartJson??>
        <div class="card chart-card">
            <div class="card-head chart-head"><span>Followers</span><div class="chart-controls"></div></div>
            <div class="rank-chart" data-chart="${view.followersChartJson}"></div>
        </div>
    </#if>

    <div class="card">
        <div class="card-head chart-head">
            <span>Posts</span>
            <div class="chart-controls">
                <div class="chart-seg"><#list view.periods as p><a class="<#if p.active>on</#if>" href="${p.href}">${p.label}</a></#list></div>
                <div class="chart-seg"><#list view.accountFilters as p><a class="<#if p.active>on</#if>" href="${p.href}">${p.label}</a></#list></div>
                <div class="chart-seg"><a class="<#if view.trialFilter.active>on</#if>" href="${view.trialFilter.href}">${view.trialFilter.label}</a></div>
            </div>
        </div>
        <#if (view.posts?size > 0)>
            <div class="table-scroll">
                <table class="kw-table js-table">
                    <thead>
                    <tr>
                        <th>Post</th>
                        <th class="filter">Account</th>
                        <th>Published</th>
                        <th class="num">Age</th>
                        <th class="num">Views</th>
                        <th class="num">Reach</th>
                        <th class="num" title="Views at 2 h ÷ the account's median at 2 h">H+2</th>
                        <th class="num" title="Views at 24 h">24 h</th>
                        <th class="num" title="The account's median at 24 h">Median 24 h</th>
                        <th class="num" title="Views at 24 h ÷ the account's median at 24 h">H+24</th>
                        <th class="num" title="Views at 3 days ÷ the account's median at 3 days">D+3</th>
                        <th class="num" title="Likes in % of views">Likes</th>
                        <th class="num" title="Comments in % of views">Comm.</th>
                        <th class="num" title="Shares in % of views">Shares</th>
                        <th class="num" title="Saves in % of views">Saves</th>
                        <th class="num">Skip</th>
                        <th class="num">Avg watch</th>
                        <th class="num" title="Trigger DMs sent">DMs</th>
                        <th class="filter">Type</th>
                    </tr>
                    </thead>
                    <tbody>
                    <#list view.posts as p>
                        <tr>
                            <td class="term"><a class="row-link" href="/posts/${p.postId}">${p.label}</a></td>
                            <td>${p.account}</td>
                            <td class="muted" data-sort="${p.publishedSort?c}">${p.published}</td>
                            <td class="num" data-sort="${p.ageSort?c}">${p.age}</td>
                            <td class="num" data-sort="${p.viewsSort?c}">${p.views}</td>
                            <td class="num" data-sort="${p.reachSort?c}">${p.reach}</td>
                            <td class="num" data-sort="${p.h2Sort?c}">${p.h2}</td>
                            <td class="num" data-sort="${p.h24ViewsSort?c}">${p.h24Views}</td>
                            <td class="num">${p.h24Median}</td>
                            <td class="num" data-sort="${p.medianMultiple24hSort?c}"><#if p.medianMultiple24hClass?has_content><span class="pill ${p.medianMultiple24hClass}">${p.medianMultiple24h}</span><#else>${p.medianMultiple24h}</#if></td>
                            <td class="num" data-sort="${p.d3Sort?c}">${p.d3}</td>
                            <td class="num">${p.likes}</td>
                            <td class="num">${p.comments}</td>
                            <td class="num">${p.shares}</td>
                            <td class="num">${p.saves}</td>
                            <td class="num">${p.skip}</td>
                            <td class="num">${p.averageWatch}</td>
                            <td class="num">${p.dms}</td>
                            <td>${p.trial}</td>
                        </tr>
                    </#list>
                    </tbody>
                </table>
            </div>
        <#else>
            <div class="empty">
                <p class="empty-title">No live post in this period</p>
                <p class="muted">Posts appear here once published, or imported from a connected account.</p>
            </div>
        </#if>
    </div>
</@l.page>

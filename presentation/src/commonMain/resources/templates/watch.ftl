<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<#macro videos rows empty>
    <#if (rows?size > 0)>
        <div class="table-scroll">
            <table class="kw-table js-table">
                <thead>
                <tr>
                    <th>Post</th>
                    <th class="filter">Account</th>
                    <th class="filter">Niche</th>
                    <th class="filter">Type</th>
                    <th>Published</th>
                    <th class="num">Age</th>
                    <th class="num">Views</th>
                    <th class="num" title="The age the post is compared at: its age at the latest reading, at most a week">At</th>
                    <th class="num" title="The median of the account's 10 previous posts at that age">Median</th>
                    <th class="num" title="Views ÷ the account's median at the same age">Multiple</th>
                    <th class="num" title="Likes in % of views">Likes</th>
                    <th class="num" title="Comments in % of views">Comm.</th>
                </tr>
                </thead>
                <tbody>
                <#list rows as v>
                    <tr>
                        <td class="term"><#if v.link??><a class="row-link" href="${v.link}" target="_blank" rel="noopener">${v.label}</a><#else>${v.label}</#if></td>
                        <td>${v.username}</td>
                        <td>${v.niche}</td>
                        <td>${v.type}</td>
                        <td class="muted" data-sort="${v.publishedSort?c}">${v.published}</td>
                        <td class="num" data-sort="${v.ageSort?c}">${v.age}</td>
                        <td class="num" data-sort="${v.viewsSort?c}">${v.views}</td>
                        <td class="num">${v.comparedAt}</td>
                        <td class="num">${v.accountMedian}</td>
                        <td class="num" data-sort="${v.medianMultipleSort?c}"><#if v.medianMultipleClass?has_content><span class="pill ${v.medianMultipleClass}">${v.medianMultiple}</span><#else>${v.medianMultiple}</#if></td>
                        <td class="num">${v.likeRate}</td>
                        <td class="num">${v.commentRate}</td>
                    </tr>
                </#list>
                </tbody>
            </table>
        </div>
    <#else>
        <div class="empty"><p class="muted">${empty}</p></div>
    </#if>
</#macro>
<#macro profile title p>
    <div class="card stat">
        <div class="stat-title">${title}</div>
        <div class="stat-big mono">${p.count}</div>
        <div class="muted">median views ${p.medianViews} · median multiple ${p.medianMultiple}</div>
        <div class="muted">caption ${p.medianCaptionLength} · likes ${p.medianLikeRate} · comments ${p.medianCommentRate}</div>
        <div class="muted">hours (UTC) ${p.hoursUtc} · ${p.mediaTypes}</div>
    </div>
</#macro>
<@l.page view.layout>
    <section class="page-head">
        <h1>Watch</h1>
        <p class="lede">Other people's public professional Instagram accounts, read once a day through Business
            Discovery (no login of theirs). Each post is compared to its own account's usual at the same age: the
            median of its 10 previous posts. No verdict before 24 hours.</p>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <div class="card">
        <div class="card-head">Follow an account</div>
        <div class="card-body">
            <form class="row-actions" method="post" action="/watch/follow">
                <input class="in" type="text" name="username" placeholder="@username or profile link" required>
                <input class="in" type="text" name="niche" placeholder="Niche (optional)">
                <button class="btn btn-sm" type="submit">Follow</button>
            </form>
        </div>
    </div>

    <div class="card">
        <div class="card-head">Followed accounts</div>
        <#if (view.accounts?size > 0)>
            <div class="table-scroll">
                <table class="kw-table js-table">
                    <thead>
                    <tr>
                        <th>Account</th>
                        <th class="filter">Niche</th>
                        <th class="num">Followers</th>
                        <th class="num">7 days</th>
                        <th class="num">Posts</th>
                        <th class="num" title="Median views after a week of the 10 latest posts">Median</th>
                        <th class="num" title="The same median for the 10 posts before">Before</th>
                        <th class="num" title="Median ÷ the one before: halved or doubled is a median break">Shift</th>
                        <th class="num" title="Posts of the last 30 days at ×3 and more">×3+</th>
                        <th class="num" title="Posts of the last 30 days under half the median">Flops</th>
                        <th>Last read</th>
                        <th class="nosort"></th>
                    </tr>
                    </thead>
                    <tbody>
                    <#list view.accounts as a>
                        <tr>
                            <td><a class="row-link" href="https://www.instagram.com/${a.username}/" target="_blank" rel="noopener">@${a.username}</a>
                                <#if a.name??><div class="muted">${a.name}</div></#if>
                                <#if a.error??><div class="muted" title="${a.error}">⚠ ${a.error}</div></#if></td>
                            <td>${a.niche}</td>
                            <td class="num" data-sort="${a.followersSort?c}">${a.followers}</td>
                            <td class="num">${a.followersGained7d}</td>
                            <td class="num">${a.videos}</td>
                            <td class="num" data-sort="${a.medianViewsSort?c}">${a.medianViews}</td>
                            <td class="num">${a.previousMedianViews}</td>
                            <td class="num"><#if a.medianShiftClass?has_content><span class="pill ${a.medianShiftClass}">${a.medianShift}</span><#else>${a.medianShift}</#if></td>
                            <td class="num">${a.outliers}</td>
                            <td class="num">${a.flops}</td>
                            <td class="muted">${a.lastRead}</td>
                            <td>
                                <form class="inline-form" method="post" action="/watch/${a.id}/read">
                                    <button class="btn btn-sm btn-ghost" type="submit">Read now</button>
                                </form>
                                <form class="inline-form" method="post" action="/watch/${a.id}/unfollow"
                                      onsubmit="return confirm('Unfollow @${a.username}? Its readings are deleted.')">
                                    <button class="btn btn-sm btn-ghost" type="submit">Unfollow</button>
                                </form>
                            </td>
                        </tr>
                    </#list>
                    </tbody>
                </table>
            </div>
        <#else>
            <div class="empty">
                <p class="empty-title">No account followed yet</p>
                <p class="muted">Follow a business or creator account above; personal accounts cannot be read.</p>
            </div>
        </#if>
    </div>

    <div class="stat-grid stat-grid-4">
        <@profile "Winners (×${view.minMultiple} and more)" view.winners />
        <@profile "Flops (under half)" view.losers />
    </div>

    <div class="card">
        <div class="card-head chart-head">
            <span>To look at</span>
            <div class="chart-controls">
                <div class="chart-seg"><#list view.multiples as p><a class="<#if p.active>on</#if>" href="${p.href}">${p.label}</a></#list></div>
                <div class="chart-seg"><#list view.periods as p><a class="<#if p.active>on</#if>" href="${p.href}">${p.label}</a></#list></div>
                <div class="chart-seg"><#list view.niches as p><a class="<#if p.active>on</#if>" href="${p.href}">${p.label}</a></#list></div>
            </div>
        </div>
        <@videos view.outliers "No post at ×${view.minMultiple} its account's median in this period." />
    </div>

    <div class="card">
        <div class="card-head">Flops</div>
        <@videos view.flops "No post under half its account's median in this period." />
    </div>
</@l.page>

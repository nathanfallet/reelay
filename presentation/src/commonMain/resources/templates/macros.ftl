<#-- Shared pieces of the dashboard pages. -->

<#-- Call as <#if view.notice??><@m.notice view.notice /></#if>. -->
<#macro notice n>
    <div class="notice <#if n.ok>notice-ok<#else>notice-error</#if>">${n.message}</div>
</#macro>

<#macro comment c back>
    <div class="comment">
        <div class="comment-meta">
            <strong>${c.author}</strong>
            <span>${c.time}</span>
            <#if c.account?has_content><span>on ${c.account}</span></#if>
            <#if c.postId??><a href="/posts/${c.postId}">${c.postLabel}</a></#if>
            <span class="pill ${c.stateClass}">${c.state}</span>
        </div>
        <p class="comment-text">${c.text}</p>
        <#list c.replies as r>
            <div class="reply">
                <span class="muted">${r.kind} · ${r.time}</span>
                <span class="pill ${r.statusClass}">${r.status}</span>
                <div>${r.text}</div>
                <#if r.error??><div class="err">${r.error}</div></#if>
            </div>
        </#list>
        <#if c.canReply>
            <form class="reply-form" method="post" action="/comments/${c.id}/reply">
                <input type="hidden" name="back" value="${back}">
                <input class="in" type="text" name="text" placeholder="Reply…" required>
                <label class="muted"><input type="checkbox" name="private"> privately</label>
                <button class="btn btn-sm" type="submit">Reply</button>
            </form>
            <form class="reply-form" method="post" action="/comments/${c.id}/ignore">
                <input type="hidden" name="back" value="${back}">
                <#if c.ignored>
                    <input type="hidden" name="ignored" value="false">
                    <button class="btn btn-sm btn-ghost" type="submit">Un-ignore</button>
                <#else>
                    <button class="btn btn-sm btn-ghost" type="submit">Ignore</button>
                </#if>
            </form>
        </#if>
    </div>
</#macro>

<#macro alertRow a>
    <tr>
        <td class="col-when muted" data-sort="${a.time}">${a.time}</td>
        <td><span class="pill ${a.kindClass}">${a.kind}</span></td>
        <td>${a.message}<#if a.postId??> · <a href="/posts/${a.postId}">post</a></#if></td>
        <td class="muted">${a.account}</td>
        <td>
            <#if a.acknowledged>
                <span class="muted">seen</span>
            <#else>
                <form class="inline-form" method="post" action="/alerts/${a.id}/acknowledge">
                    <button class="btn btn-sm btn-ghost" type="submit">Acknowledge</button>
                </form>
            </#if>
        </td>
    </tr>
</#macro>

<#macro publicationTable rows showPost showMetrics postId=0>
    <div class="table-scroll">
        <table class="kw-table js-table">
            <thead>
            <tr>
                <#if showPost><th>Post</th></#if>
                <th class="filter">Account</th>
                <th class="filter">State</th>
                <th class="col-when">When</th>
                <#if showMetrics>
                    <th class="num">Views</th>
                    <th class="num">Reach</th>
                    <th class="num">Likes</th>
                    <th class="num">Comments</th>
                    <th class="num">Shares</th>
                    <th class="num">Saves</th>
                    <th class="nosort">Reading</th>
                </#if>
                <#if postId != 0><th class="nosort"></th></#if>
            </tr>
            </thead>
            <tbody>
            <#list rows as p>
                <tr>
                    <#if showPost><td><a class="row-link" href="/posts/${p.postId}">${p.postLabel}</a></td></#if>
                    <td>${p.account} <span class="chip">${p.platform}</span></td>
                    <td>
                        <span class="pill ${p.stateClass}">${p.state}</span>
                        <#if p.url??> <a href="${p.url}" target="_blank" rel="noopener">open ↗</a></#if>
                        <#if p.error??><div class="err">${p.error}</div></#if>
                    </td>
                    <td class="col-when muted" data-sort="${p.timeSort}">${p.time}</td>
                    <#if showMetrics>
                        <td class="num" data-sort="${p.viewsSort}">${p.views}</td>
                        <td class="num">${p.reach}</td>
                        <td class="num">${p.likes}</td>
                        <td class="num">${p.comments}</td>
                        <td class="num">${p.shares}</td>
                        <td class="num">${p.saves}</td>
                        <td class="muted mono-sm">${p.checkpoint}</td>
                    </#if>
                    <#if postId != 0>
                        <td class="row-actions">
                            <#if p.canRetry>
                                <form class="inline-form" method="post" action="/posts/${postId}/publications/${p.id}/retry">
                                    <button class="btn btn-sm" type="submit">Retry</button>
                                </form>
                            </#if>
                            <#if p.state == "published">
                                <form class="inline-form" method="post" action="/posts/${postId}/publications/${p.id}/refresh">
                                    <button class="btn btn-sm btn-ghost" type="submit">Refresh metrics</button>
                                </form>
                            </#if>
                        </td>
                    </#if>
                </tr>
            </#list>
            </tbody>
        </table>
    </div>
</#macro>

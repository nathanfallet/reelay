<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <a class="back" href="/posts">← All posts</a>
        <h1><#if view.title??>${view.title}<#else>Post ${view.id}</#if></h1>
        <p class="lede">
            <span class="pill ${view.statusClass}">${view.status}</span>
            · created ${view.created} · planned for ${view.scheduledAt}
            <#list view.options as o> · <span class="chip">${o}</span></#list>
        </p>
        <div class="head-actions row-actions">
            <#if view.canCancel>
                <form class="inline-form" method="post" action="/posts/${view.id}/cancel"
                      onsubmit="return confirm('Cancel the publications that are not live yet?')">
                    <button class="btn btn-ghost" type="submit">Cancel upcoming</button>
                </form>
            </#if>
            <#if view.canDelete>
                <form class="inline-form" method="post" action="/posts/${view.id}/delete"
                      onsubmit="return confirm('Delete this post?')">
                    <button class="btn btn-ghost" type="submit">Delete</button>
                </form>
            </#if>
        </div>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <div class="detail-grid">
        <div class="stack">
            <div class="card">
                <div class="card-head">Publications</div>
                <#if (view.publications?size > 0)>
                    <@m.publicationTable rows=view.publications showPost=false showMetrics=true postId=view.id />
                <#else>
                    <div class="empty"><p class="empty-title">Draft</p>
                        <p class="muted">No account chosen yet.</p></div>
                </#if>
            </div>

            <#if view.chartJson??>
                <div class="card chart-card">
                    <div class="card-head chart-head"><span>Views over time</span><div class="chart-controls"></div></div>
                    <div class="rank-chart" data-chart="${view.chartJson}"></div>
                </div>
            </#if>

            <#if view.curveJson??>
                <div class="card chart-card">
                    <div class="card-head chart-head"><span>Views by age, against the account's median</span><div class="chart-controls"></div></div>
                    <div class="rank-chart" data-chart="${view.curveJson}"></div>
                </div>
            </#if>

            <#if view.retentionJson??>
                <div class="card chart-card">
                    <div class="card-head chart-head"><span>Retention: viewers still watching</span><div class="chart-controls"></div></div>
                    <div class="rank-chart" data-chart="${view.retentionJson}"></div>
                </div>
            </#if>

            <#if (view.snapshots?size > 0)>
                <div class="card">
                    <div class="card-head">Metric readings</div>
                    <div class="table-scroll">
                        <table class="kw-table">
                            <thead><tr>
                                <th>Account</th><th>Reading</th><th class="col-when">Captured</th>
                                <th class="num">Views</th><th class="num">Reach</th><th class="num">Likes</th>
                                <th class="num">Comments</th><th class="num">Shares</th><th class="num">Saves</th>
                                <th class="num">Avg watch</th><th class="num">Completion</th>
                            </tr></thead>
                            <tbody>
                            <#list view.snapshots as s>
                                <tr>
                                    <td>${s.account}</td><td class="mono-sm">${s.checkpoint}</td><td class="col-when muted">${s.captured}</td>
                                    <td class="num">${s.views}</td><td class="num">${s.reach}</td><td class="num">${s.likes}</td>
                                    <td class="num">${s.comments}</td><td class="num">${s.shares}</td><td class="num">${s.saves}</td>
                                    <td class="num">${s.averageWatch}</td><td class="num">${s.completion}</td>
                                </tr>
                            </#list>
                            </tbody>
                        </table>
                    </div>
                </div>
            </#if>

            <div class="card">
                <div class="card-head">Comments</div>
                <#if (view.comments?size > 0)>
                    <#list view.comments as c><@m.comment c "/posts/${view.id}" /></#list>
                <#else>
                    <div class="empty"><p class="muted">No comment collected yet.</p></div>
                </#if>
            </div>
        </div>

        <div class="stack">
            <div class="card">
                <div class="card-head">Content</div>
                <div class="card-body">
                    <p class="caption">${view.caption}</p>
                    <#if view.hashtags?has_content><p class="muted">${view.hashtags}</p></#if>
                    <#if !view.media?has_content><p class="muted section-gap">No file in reelay: this post was imported from the platform.</p></#if>
                    <dl class="kv section-gap">
                        <#list view.media as md>
                            <dt>${md.kind}</dt><dd>${md.fileName} <span class="muted">${md.details}</span></dd>
                        </#list>
                    </dl>
                </div>
            </div>

            <div class="card">
                <div class="card-head">Comment → DM triggers</div>
                <div class="card-body">
                    <#if (view.triggers?size > 0)>
                        <dl class="kv">
                            <#list view.triggers as t>
                                <dt><span class="code">${t.keyword}</span></dt>
                                <dd>
                                    ${t.dmMessage}
                                    <#if t.publicReply??><div class="muted">public reply: ${t.publicReply}</div></#if>
                                    <div class="row-actions">
                                        <#if t.active><span class="pill pill-ok">active</span><#else><span class="pill">paused</span></#if>
                                        <form class="inline-form" method="post" action="/posts/${view.id}/triggers/${t.id}/active">
                                            <input type="hidden" name="active" value="${(!t.active)?c}">
                                            <button class="btn btn-sm btn-ghost" type="submit"><#if t.active>Pause<#else>Resume</#if></button>
                                        </form>
                                        <form class="inline-form" method="post" action="/posts/${view.id}/triggers/${t.id}/delete"
                                              onsubmit="return confirm('Delete this trigger?')">
                                            <button class="btn btn-sm btn-ghost" type="submit">Delete</button>
                                        </form>
                                    </div>
                                </dd>
                            </#list>
                        </dl>
                    <#elseif !view.supportsTriggers>
                        <p class="muted">None of this post's platforms supports private replies.</p>
                    </#if>
                    <#if view.supportsTriggers>
                        <form method="post" action="/posts/${view.id}/triggers" class="stack section-gap">
                            <input class="in" type="text" name="keyword" placeholder="Keyword (e.g. GUIDE)" required>
                            <textarea class="in" name="dmMessage" placeholder="Private message sent once per person" required></textarea>
                            <input class="in" type="text" name="publicReply" placeholder="Optional public reply, e.g. Sent you a DM!">
                            <button class="btn btn-sm" type="submit">Add trigger</button>
                        </form>
                    </#if>
                </div>
            </div>

            <#if (view.deliveries?size > 0)>
                <div class="card">
                    <div class="card-head">DM log<#if view.deliverySummary??> <span class="muted">· ${view.deliverySummary}</span></#if></div>
                    <table class="kw-table">
                        <tbody>
                        <#list view.deliveries as d>
                            <tr>
                                <td>${d.recipient}<div class="muted">${d.time}</div></td>
                                <td>
                                    <span class="pill ${d.dmClass}">DM ${d.dmStatus}</span>
                                    <#if d.seen??><span class="pill">seen ${d.seen}</span></#if>
                                    <#if d.publicReplyStatus??><span class="pill">reply ${d.publicReplyStatus}</span></#if>
                                    <#if d.dmError??><div class="err">${d.dmError}</div></#if>
                                    <#if d.publicReplyError??><div class="err">${d.publicReplyError}</div></#if>
                                </td>
                            </tr>
                        </#list>
                        </tbody>
                    </table>
                </div>
            </#if>

            <#if (view.accounts?size > 0)>
                <div class="card">
                    <div class="card-head">Published by hand?</div>
                    <div class="card-body">
                        <p class="muted">Register it to track its metrics and comments (e.g. after posting an inbox draft).</p>
                        <form method="post" action="/posts/${view.id}/manual" class="stack">
                            <select class="in" name="accountId">
                                <#list view.accounts as a><option value="${a.id}">${a.label}</option></#list>
                            </select>
                            <input class="in" type="text" name="reference" placeholder="The post's URL or id on the platform" required>
                            <button class="btn btn-sm btn-ghost" type="submit">Register publication</button>
                        </form>
                    </div>
                </div>
            </#if>
        </div>
    </div>
</@l.page>

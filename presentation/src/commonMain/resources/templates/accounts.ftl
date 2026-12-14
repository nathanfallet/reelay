<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <h1>Accounts</h1>
        <p class="lede">Connect as many accounts as you want, on every platform. Connecting opens the platform's
            own consent screen; tokens are sealed in the database and refreshed in the background.</p>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <div class="platform-grid">
        <#list view.platforms as p>
            <div class="card platform-card">
                <div class="card-head"><span class="grow">${p.label}</span><span class="chip">${p.method}</span></div>
                <div class="card-body">
                    <div class="caps"><#list p.capabilities as c><span class="chip">${c}</span></#list></div>
                    <#if p.configured>
                        <a class="btn" href="/accounts/connect/${p.slug}">Connect a ${p.label} account</a>
                    <#else>
                        <p class="muted">Set the ${p.label} app credentials on the <a href="/settings">Settings</a> page first.</p>
                    </#if>
                </div>
            </div>
        </#list>
    </div>

    <div class="card">
        <div class="card-head">Connected accounts</div>
        <#if (view.accounts?size > 0)>
            <div class="table-scroll">
                <table class="kw-table">
                    <thead><tr>
                        <th>Account</th><th>Status</th><th>Cadence</th><th class="col-when">Connected</th><th class="col-when">Last import</th><th class="nosort"></th>
                    </tr></thead>
                    <tbody>
                    <#list view.accounts as a>
                        <tr>
                            <td>@${a.username} <span class="chip">${a.platform}</span>
                                <#if a.displayName??><div class="muted">${a.displayName}</div></#if></td>
                            <td><span class="pill ${a.statusClass}">${a.status}</span>
                                <#if a.statusMessage??><div class="err">${a.statusMessage}</div></#if></td>
                            <td>
                                <form class="row-actions" method="post" action="/accounts/${a.id}/cadence">
                                    <input class="in in-sm" type="number" min="1" name="maxPostsPerDay" value="${a.maxPostsPerDay}"
                                           placeholder="${view.defaultMaxPostsPerDay}" title="Most posts per 24 h">
                                    <span class="muted">/ 24 h, gap</span>
                                    <input class="in in-sm" type="number" min="0" name="minGapMinutes" value="${a.minGapMinutes}"
                                           placeholder="${view.defaultMinGapMinutes}" title="Least minutes between posts">
                                    <span class="muted">min</span>
                                    <button class="btn btn-sm btn-ghost" type="submit">Save</button>
                                </form>
                            </td>
                            <td class="col-when muted">${a.connected}</td>
                            <td class="col-when muted">${a.lastImport}
                                <#if a.importError??><div class="err">${a.importError}</div></#if></td>
                            <td class="row-actions">
                                <form class="inline-form" method="post" action="/accounts/${a.id}/import"
                                      title="Bring in the posts already on the account (also done on its own every 6 hours)">
                                    <button class="btn btn-sm btn-ghost" type="submit">Import posts</button>
                                </form>
                                <a class="btn btn-sm btn-ghost" href="/accounts/connect/${a.platform?lower_case}">Reconnect</a>
                                <form class="inline-form" method="post" action="/accounts/${a.id}/delete"
                                      onsubmit="return confirm('Remove @${a.username} from reelay? Its posts stay on the platform.')">
                                    <button class="btn btn-sm btn-ghost" type="submit">Remove</button>
                                </form>
                            </td>
                        </tr>
                    </#list>
                    </tbody>
                </table>
            </div>
            <p class="form-hint card-body">Empty cadence fields use the defaults from Settings
                (${view.defaultMaxPostsPerDay} posts per 24 h, ${view.defaultMinGapMinutes} minutes apart).</p>
        <#else>
            <div class="empty"><p class="empty-title">No account yet</p>
                <p class="muted">Use a Connect button above.</p></div>
        </#if>
    </div>
</@l.page>

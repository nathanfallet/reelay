<#import "layout.ftl" as l>
<@l.page view.layout>
    <section class="page-head">
        <h1>Settings</h1>
        <p class="lede">Everything about the platforms lives here, not in environment variables: your own
            Meta / TikTok / Google app credentials, the public URL, and the guard-rails. Secrets are sealed in
            the database and never shown again — leave a secret field empty to keep the stored value.</p>
    </section>

    <#if view.error??>
        <div class="notice notice-error">${view.error}</div>
    </#if>
    <#if view.saved>
        <div class="notice notice-ok">Settings saved.</div>
    </#if>

    <div class="notice">
        <strong>OAuth redirect URIs</strong> to register in each platform's developer console:
        <ul>
            <#list view.redirectUris as r>
                <li>${r.platform}: <span class="code">${r.uri}</span></li>
            </#list>
        </ul>
    </div>

    <form method="post" action="/settings">
        <#list view.groups as g>
            <div class="card settings-group">
                <div class="card-head">${g.label}</div>
                <p class="muted">${g.description}</p>
                <div class="form-grid">
                    <#list g.settings as s>
                        <label for="${s.key}">${s.label}</label>
                        <div class="field">
                            <#if s.secret>
                                <input class="in" type="password" id="${s.key}" name="${s.key}" autocomplete="off"
                                       placeholder="<#if s.stored>•••••••• (stored — type to replace)<#else>not set</#if>">
                            <#else>
                                <input class="in" type="text" id="${s.key}" name="${s.key}" value="${s.value}"
                                       placeholder="${s.placeholder}">
                            </#if>
                            <span class="form-hint">
                                <#if s.stored><span class="pill pill-ok">set</span><#else><span class="pill">default</span></#if>
                                ${s.description}
                            </span>
                            <#if s.secret && s.stored>
                                <label class="muted"><input type="checkbox" name="clear" value="${s.key}"> remove the stored secret</label>
                            </#if>
                        </div>
                    </#list>
                </div>
            </div>
        </#list>
        <div class="form-actions">
            <button class="btn" type="submit">Save settings</button>
        </div>
    </form>
</@l.page>

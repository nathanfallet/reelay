<#import "layout.ftl" as l>
<@l.page view.layout>
    <div class="card login-card">
        <div class="card-head">Sign in</div>
        <p class="muted">This reelay instance is protected by an access token (<span class="code">REELAY_ACCESS_TOKEN</span>).</p>
        <#if view.error??><div class="notice notice-error">${view.error}</div></#if>
        <form method="post" action="/login">
            <input type="hidden" name="next" value="${view.next}">
            <input class="in" type="password" name="token" placeholder="Access token" autofocus style="width:100%">
            <div class="form-actions"><button class="btn" type="submit">Sign in</button></div>
        </form>
    </div>
</@l.page>

<#import "layout.ftl" as l>
<#import "macros.ftl" as m>
<@l.page view.layout>
    <section class="page-head">
        <h1>Comments</h1>
        <p class="lede">Every comment on your publications, collected in the background. Reply publicly, reply
            privately, or ignore what needs no answer.</p>
    </section>
    <#if view.notice??><@m.notice view.notice /></#if>

    <nav class="filters">
        <#list view.filters as f><a href="${f.href}"<#if f.active> class="active"</#if>>${f.label}</a></#list>
    </nav>

    <div class="card">
        <#if (view.comments?size > 0)>
            <#list view.comments as c><@m.comment c "/comments" /></#list>
        <#else>
            <div class="empty"><p class="empty-title">Nothing here</p>
                <p class="muted">Comments appear once reelay polls your live publications.</p></div>
        </#if>
    </div>
</@l.page>

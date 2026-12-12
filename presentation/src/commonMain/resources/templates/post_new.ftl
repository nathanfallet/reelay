<#import "layout.ftl" as l>
<@l.page view.layout>
    <section class="page-head">
        <a class="back" href="/posts">← All posts</a>
        <h1>New post</h1>
        <p class="lede">One video makes a reel / short; several media make a carousel. Each account's cadence
            guard and each platform's limits are checked before anything is scheduled.</p>
    </section>
    <#if view.error??>
        <div class="notice notice-error">${view.error}</div>
    </#if>

    <form method="post" action="/posts/new" enctype="multipart/form-data">
        <div class="card settings-group">
            <div class="card-head">Media</div>
            <div class="card-body form-grid">
                <label for="files">Upload</label>
                <div class="field">
                    <input class="in" type="file" id="files" name="files" multiple accept="video/*,image/*">
                    <span class="form-hint">In display order. Uploaded files land in the library, so nothing is lost if the post is refused.</span>
                </div>
                <label>Or from the library</label>
                <div class="field">
                    <#if (view.media?size > 0)>
                        <div class="pick-list">
                            <#list view.media as md>
                                <label><input type="checkbox" name="mediaIds" value="${md.id}"<#if md.checked> checked</#if>>
                                    <span>${md.fileName}</span> <span class="muted">${md.kind} · ${md.details}</span></label>
                            </#list>
                        </div>
                    <#else>
                        <span class="muted">The library is empty.</span>
                    </#if>
                </div>
            </div>
        </div>

        <div class="card settings-group section-gap">
            <div class="card-head">Content</div>
            <div class="card-body form-grid">
                <label for="caption">Caption</label>
                <div class="field"><textarea class="in" id="caption" name="caption" required>${view.caption}</textarea></div>
                <label for="hashtags">Hashtags</label>
                <div class="field">
                    <input class="in" type="text" id="hashtags" name="hashtags" value="${view.hashtags}" placeholder="#shortvideo #tips">
                    <span class="form-hint">Appended to the caption.</span>
                </div>
                <label for="title">Title</label>
                <div class="field">
                    <input class="in" type="text" id="title" name="title" value="${view.title}">
                    <span class="form-hint">For platforms that have one (YouTube).</span>
                </div>
            </div>
        </div>

        <div class="card settings-group section-gap">
            <div class="card-head">Where and when</div>
            <div class="card-body form-grid">
                <label>Accounts</label>
                <div class="field">
                    <#if (view.accounts?size > 0)>
                        <div class="pick-list">
                            <#list view.accounts as a>
                                <label><input type="checkbox" name="accountIds" value="${a.id}"<#if a.checked> checked</#if>> ${a.label}</label>
                            </#list>
                        </div>
                        <span class="form-hint">None selected keeps the post as a draft.</span>
                    <#else>
                        <span class="muted">No account yet: <a href="/accounts">connect one</a>. The post will be a draft.</span>
                    </#if>
                </div>
                <label for="scheduledAt">Publish at</label>
                <div class="field">
                    <input class="in" type="datetime-local" id="scheduledAt" name="scheduledAt" value="${view.scheduledAt}">
                    <span class="form-hint">Time zone ${view.timeZone}. Empty publishes now.</span>
                </div>
                <label>Options</label>
                <div class="field">
                    <label><input type="checkbox" name="aiGenerated"<#if view.aiGenerated> checked</#if>> Label as AI-generated (where supported)</label>
                    <label><input type="checkbox" name="hideFromFeed"<#if !view.shareToFeed> checked</#if>> Instagram: keep the reel out of the feed</label>
                    <select class="in" name="trialReel">
                        <option value=""<#if view.trialReel == ""> selected</#if>>Regular reel</option>
                        <option value="MANUAL"<#if view.trialReel == "MANUAL"> selected</#if>>Instagram trial reel, graduated by hand</option>
                        <option value="SS_PERFORMANCE"<#if view.trialReel == "SS_PERFORMANCE"> selected</#if>>Instagram trial reel, graduates if it performs</option>
                    </select>
                </div>
            </div>
        </div>

        <div class="form-actions">
            <a class="btn btn-ghost" href="/posts">Cancel</a>
            <button class="btn" type="submit">Create post</button>
        </div>
    </form>
</@l.page>

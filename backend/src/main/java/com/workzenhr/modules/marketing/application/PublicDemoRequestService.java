package com.workzenhr.modules.marketing.application;

/**
 * Public demo-request intake consumed by the marketing site.
 * Source (TS): {@code platform-admin/services/demo-request.service.server.ts#submitDemoRequest}
 * behind {@code platform-admin/api/public/demo-request/route.ts}.
 *
 * <p>Ownership note: the DemoRequest model, its repository and its lifecycle
 * (NEW -&gt; CONTACTED -&gt; CLOSED, legal hold, anonymisation) are
 * platform-admin-owned — marketing deliberately has no JPA entity or
 * repository for it (see docs/modules/marketing.md). The future implementation
 * must delegate to the platform-admin-owned write and keep the TS anti-abuse
 * behaviour (per-IP rate limit, honeypot drop with indistinguishable success,
 * email lower-cased before insert) in the route/implementation layer.
 */
public interface PublicDemoRequestService {

    /** Stores one marketing demo request (status NEW in TS). */
    DemoRequestSubmitResponse submitDemoRequest(SubmitDemoRequestRequest request);
}

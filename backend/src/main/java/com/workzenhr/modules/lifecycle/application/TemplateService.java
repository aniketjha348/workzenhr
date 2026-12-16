package com.workzenhr.modules.lifecycle.application;

/** Port of {@code services/template.service.server.ts}. Interface only. */
public interface TemplateService {

    /** GET /lifecycle/templates — all tenant templates, kind/category/title order. */
    TemplateListResponseDto listTemplates(LifecycleActorContext ctx);

    /** POST /lifecycle/templates (201) — create a checklist template. */
    TemplateResponseDto createTemplate(LifecycleActorContext ctx, TemplateCreateRequestDto body);

    /** PATCH /lifecycle/templates/{id} — tenant-scoped update. */
    TemplateResponseDto patchTemplate(LifecycleActorContext ctx, String id, TemplatePatchRequestDto body);

    /** DELETE /lifecycle/templates/{id} — soft delete (deletedAt stamped in TS). */
    OkDto deleteTemplate(LifecycleActorContext ctx, String id);
}

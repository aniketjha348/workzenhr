package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Letter-template operations — port of
 * {@code letter-template.service.server.ts}. Interface only. Create/patch/
 * delete require perm letters:manage (enforced in the controller and in
 * the service implementation). Duplicate names (partial unique index over
 * non-deleted rows) and delete-while-in-use surface as conflicts in TS.
 */
public interface LetterTemplateService {

    /** GET /letters/templates — any workspace member; without letters:manage only active templates. */
    List<LetterTemplateDTO> listLetterTemplates(LetterActorContext ctx);

    /** POST /letters/templates (perm letters:manage). requiresApproval/active default true. */
    LetterTemplateDTO createLetterTemplate(LetterActorContext ctx, LetterTemplateCreateInput input);

    /** PATCH /letters/templates/{id} (perm letters:manage); at least one field required. */
    LetterTemplateDTO patchLetterTemplate(LetterActorContext ctx, String id, LetterTemplatePatchInput input);

    /**
     * DELETE /letters/templates/{id} (perm letters:manage) — soft delete,
     * refused (409 TEMPLATE_IN_USE in TS) while any letter request
     * references the template.
     */
    void deleteLetterTemplate(LetterActorContext ctx, String id);
}

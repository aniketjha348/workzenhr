package com.workzenhr.modules.performance.application;

import java.util.List;

/** Appraisal template builder operations (issue #113). */
public interface AppraisalTemplateService {

    List<AppraisalTemplateDTO> listTemplates(ReviewActorContext ctx);

    AppraisalTemplateDTO createTemplate(ReviewActorContext ctx, AppraisalTemplateRequestDTO body);

    AppraisalTemplateDTO patchTemplate(ReviewActorContext ctx, String id, AppraisalTemplateRequestDTO body);
}

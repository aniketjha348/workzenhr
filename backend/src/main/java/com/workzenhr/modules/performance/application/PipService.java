package com.workzenhr.modules.performance.application;

import java.util.List;

/** PIP tracker operations (issue #113): objectives, check-ins, outcome states. */
public interface PipService {

    List<PipDTO> listPips(ReviewActorContext ctx);

    PipDTO createPip(ReviewActorContext ctx, PipCreateRequestDTO body);

    PipDTO patchPip(ReviewActorContext ctx, String id, PipPatchRequestDTO body);
}

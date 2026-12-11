package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code services/exit.service.server.ts} (re-exports
 * exit-query / exit-initiate / exit-cancel / exit-settle .server.ts) and
 * {@code services/exit-calculations.server.ts} (preview numbers).
 *
 * <p>Interface only — no implementation in this slice. Cross-module reads
 * the impl must resolve without importing other modules (payroll salary
 * structures &amp; payslip double-pay guard, leave balances, asset
 * assignments, employee status transitions, tenant-user session revoke,
 * notifications, tenant audit) are listed in docs/modules/lifecycle.md.
 * Business-rule failures surface as {@code com.workzenhr.common.BusinessException}
 * (TS {@code ApiError} codes 404/409/422 have no Java equivalent yet).
 */
public interface ExitService {

    /** GET /lifecycle/exits — register, newest first, with per-exit task progress. */
    ExitListResponseDto listExits(LifecycleActorContext ctx);

    /** POST /lifecycle/exits (201) — initiate: record + employee NOTICE_PERIOD + EXIT checklist from active templates. */
    ExitResponseDto initiateExit(LifecycleActorContext ctx, ExitInitiateRequestDto body);

    /** GET /lifecycle/exits/{id} — record + offboarding checklist + live Full &amp; Final preview. */
    ExitDetailResponseDto getExitDetail(LifecycleActorContext ctx, String id);

    /**
     * Live Full &amp; Final preview only ({@code computeExitNumbers} in
     * exit-calculations.server.ts): pro-rated salary till LWD + paid-leave
     * encashment base. Embedded in {@link #getExitDetail}; declared here as
     * its own method per the port brief — no standalone TS route exists.
     */
    ExitPreviewDto previewSettlement(LifecycleActorContext ctx, String exitId);

    /** PATCH /lifecycle/exits/{id} — cancel an INITIATED/IN_PROGRESS exit and restore the employee's pre-exit status. */
    ExitResponseDto cancelExit(LifecycleActorContext ctx, String id, ExitCancelRequestDto body);

    /** POST /lifecycle/exits/{id}/settle — settle Full &amp; Final (guarded claim), employee EXITED, sessions revoked. */
    ExitResponseDto settleExit(LifecycleActorContext ctx, String id, ExitSettleRequestDto body);
}

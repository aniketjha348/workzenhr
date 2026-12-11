package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Daily-ops retention sweep for login sessions.
 *
 * <p>Sessions are stateful and revocable: logout, password change, password
 * reset and employee exit all write rows (revoked) instead of deleting them,
 * and every login inserts one. Without a sweep the {@code session} table grows
 * for the life of the tenant, so this job is the retention policy:
 * <ul>
 *   <li>expired sessions are dropped {@value #EXPIRED_RETENTION_DAYS} days after
 *       expiry (a dead token can never authenticate again — the window is only
 *       for incident debugging);</li>
 *   <li>revoked sessions are dropped {@value #REVOKED_RETENTION_DAYS} days after
 *       revocation (covers logout / password-change / exit trails).</li>
 * </ul>
 *
 * <p>Scope: the job runs with no user session and no host context, so the
 * tenant-scoped transaction manager binds the platform role
 * ({@code BYPASSRLS}). That is deliberate and safe — it only deletes rows that
 * are already dead for every tenant, and it never reads or writes live data.
 * Both statements are set-based deletes, never a per-row loop.
 *
 * <p>Registered automatically: declaring a {@link WorkerJobPort} bean is the
 * whole registration step for {@code DailyOpsJob}.
 */
@Component
public class SessionPurgeWorkerJob implements WorkerJobPort {

    /** Job name shown in the daily-ops summary. */
    public static final String JOB_NAME = "session-purge";

    static final int EXPIRED_RETENTION_DAYS = 7;
    static final int REVOKED_RETENTION_DAYS = 30;

    private static final Logger log = LoggerFactory.getLogger(SessionPurgeWorkerJob.class);

    private final SessionRepository sessionRepository;

    public SessionPurgeWorkerJob(SessionRepository sessionRepository) {
        this.sessionRepository = sessionRepository;
    }

    @Override
    public String jobName() {
        return JOB_NAME;
    }

    @Override
    @Transactional
    public WorkerJobResult run(WorkerJobContext ctx) {
        LocalDateTime now = LocalDateTime.ofInstant(
                ctx == null || ctx.startedAt() == null ? Instant.now() : ctx.startedAt(), ZoneOffset.UTC);
        int expired = sessionRepository.deleteExpiredBefore(now.minusDays(EXPIRED_RETENTION_DAYS));
        int revoked = sessionRepository.deleteRevokedBefore(now.minusDays(REVOKED_RETENTION_DAYS));
        if (expired > 0 || revoked > 0) {
            log.info("session-purge: removed {} expired and {} revoked session row(s)", expired, revoked);
        }
        return WorkerJobResult.ok(JOB_NAME,
                "purged " + expired + " expired and " + revoked + " revoked session row(s)",
                Instant.now());
    }
}

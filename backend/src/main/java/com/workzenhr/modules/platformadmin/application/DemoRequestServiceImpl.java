package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.platformadmin.domain.DemoRequest;
import com.workzenhr.modules.platformadmin.infrastructure.DemoRequestRepository;
import com.workzenhr.modules.platformadmin.infrastructure.PlatformAuditLogRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link DemoRequestService} implementation  -  port of
 * {@code demo-request.service.server.ts}. The public submit path is the
 * domain write only (honeypot/rate-limit live in the controller/infra;
 * per-IP rate limiting is deferred cross-module, see module docs).
 * Triage patch: status NEW|CONTACTED|CLOSED and/or legalHold; no-op
 * confirmations return the row without a redundant write/audit (TS rule).
 * Retention anonymisation is a background job outside this service.
 */
@Service
@Transactional(readOnly = true)
public class DemoRequestServiceImpl implements DemoRequestService {

    private static final List<String> STATUSES = List.of("NEW", "CONTACTED", "CLOSED");

    private final DemoRequestRepository demoRequestRepository;
    private final PlatformAuditLogRepository platformAuditLogRepository;

    public DemoRequestServiceImpl(DemoRequestRepository demoRequestRepository,
                                  PlatformAuditLogRepository platformAuditLogRepository) {
        this.demoRequestRepository = demoRequestRepository;
        this.platformAuditLogRepository = platformAuditLogRepository;
    }

    @Override
    @Transactional
    public void submitDemoRequest(PublicDemoRequestDto input) {
        DemoRequest request = new DemoRequest();
        request.setName(input.name());
        request.setEmail(input.email() == null ? null : input.email().trim().toLowerCase(Locale.ROOT));
        request.setCompany(input.company());
        request.setCompanySize(blankToNull(input.companySize()));
        request.setMessage(blankToNull(input.message()));
        request.setStatus("NEW");
        request.setLegalHold(false);
        request.setCreatedAt(Instant.now());
        demoRequestRepository.save(request);
    }

    @Override
    @Transactional
    public DemoRequestResponseDto updateDemoRequest(PlatformActorContextDto actor, String id,
                                                    DemoRequestPatchDto body, String ip) {
        DemoRequest existing = findOrThrow(id);
        if (body != null && body.status() != null && !STATUSES.contains(body.status())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Status must be NEW, CONTACTED or CLOSED.");
        }
        if (body == null || (body.status() == null && body.legalHold() == null)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "At least one of status or legalHold must be provided.");
        }

        String nextStatus = body.status() != null ? body.status() : existing.getStatus();
        boolean nextLegalHold = body.legalHold() != null ? body.legalHold() : existing.isLegalHold();
        if (nextStatus.equals(existing.getStatus()) && nextLegalHold == existing.isLegalHold()) {
            return new DemoRequestResponseDto(PlatformAdminDtos.toDemoRequestDto(existing));
        }

        boolean legalHoldChanged = nextLegalHold != existing.isLegalHold();
        existing.setStatus(nextStatus);
        existing.setLegalHold(nextLegalHold);
        DemoRequest saved = demoRequestRepository.save(existing);

        String summary = "Demo request from " + saved.getName() + " (" + saved.getCompany() + ") marked "
                + saved.getStatus()
                + (legalHoldChanged ? ", legal hold " + (nextLegalHold ? "on" : "off") : "") + ".";
        PlatformAuditLogs.write(platformAuditLogRepository, actor, "demo_request.updated", "DEMO_REQUEST", id,
                summary,
                PlatformAuditLogs.metadata(Map.of(
                        "from", saved.getStatus(), "legalHoldTo", nextLegalHold)),
                ip);
        return new DemoRequestResponseDto(PlatformAdminDtos.toDemoRequestDto(saved));
    }

    private DemoRequest findOrThrow(String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Demo request not found.");
        }
        return demoRequestRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCodes.NOT_FOUND, 404,
                        "Demo request not found."));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}

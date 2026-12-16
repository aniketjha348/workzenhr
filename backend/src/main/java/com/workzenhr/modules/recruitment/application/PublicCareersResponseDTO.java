package com.workzenhr.modules.recruitment.application;

import java.util.List;

/** Payload of {@code GET /api/v1/public/careers?tenant=<slug>}. */
public record PublicCareersResponseDTO(PublicTenantDTO tenant, List<PublicJobDTO> rows) {}

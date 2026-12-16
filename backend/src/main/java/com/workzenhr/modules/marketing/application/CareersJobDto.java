package com.workzenhr.modules.marketing.application;

/**
 * One OPEN job opening in the public careers listing.
 * Source: {@code recruitment/services/careers.service.server.ts#listPublicCareers}
 * (maps a {@code JobOpening} row; {@code postedAt} is an ISO-8601 string there,
 * kept as {@link String} here to preserve the JSON contract).
 * JobOpening/Department are recruitment-owned and are not duplicated here.
 */
public record CareersJobDto(
        String id,
        String title,
        String department,
        String location,
        String employmentType,
        String workMode,
        String description,
        String postedAt) {
}

package com.workzenhr.modules.communications.application;

/** Custom-audience target as returned to clients ({@code DEPARTMENT|LOCATION|DESIGNATION}). */
public record AudienceTargetDTO(String targetType, String targetId) {
}

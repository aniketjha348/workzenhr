package com.workzenhr.modules.auth.application;

import java.util.List;

/**
 * One custom tenant role as returned by the roles endpoints — mirrors the TS
 * role DTO {@code { id, name, description, permissions }} with the stored
 * JSON permission text parsed into a list.
 */
public record CustomRoleResponse(
        String id,
        String name,
        String description,
        List<String> permissions
) {
}

package com.workzenhr.modules.auth.application;

import java.util.List;

/** Live sessions of the caller in one domain, current session first. */
public record SessionListResponse(List<SessionDTO> rows, int total) {
}

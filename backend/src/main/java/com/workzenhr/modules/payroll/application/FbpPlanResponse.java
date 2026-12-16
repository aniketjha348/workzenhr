package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;
import java.util.List;

public record FbpPlanResponse(String id, String name, String description, Boolean isActive,
                              List<FbpPlanComponentResponse> components, LocalDateTime createdAt, LocalDateTime updatedAt) {
}

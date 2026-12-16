package com.workzenhr.modules.payroll.application;

import java.util.List;

public record FbpPlanCreateRequest(String name, String description, Boolean isActive, List<FbpPlanComponentRequest> components) {
}

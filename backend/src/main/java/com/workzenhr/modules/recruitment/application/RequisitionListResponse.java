package com.workzenhr.modules.recruitment.application;

import java.util.List;

/** Requisition register payload ({@code {rows}}), mirroring the other list DTOs. */
public record RequisitionListResponse(List<RequisitionDTO> rows) {
}

package com.workzenhr.modules.billing.application;

import java.util.List;

/** Port of the {@code validateModuleKeys} result in {@code services/module-catalog.ts}. */
public record ValidateModuleKeysResultDTO(List<String> valid, List<String> invalid, List<String> duplicates) {
}

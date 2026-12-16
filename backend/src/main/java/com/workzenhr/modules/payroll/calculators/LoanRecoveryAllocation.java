package com.workzenhr.modules.payroll.calculators;

import java.math.BigDecimal;
import java.util.List;

/** Port of the {@code allocateLoanRecovery} return shape in {@code loan.ts}. */
public record LoanRecoveryAllocation(List<Integer> recoveredIndices, BigDecimal remaining) {

    public LoanRecoveryAllocation {
        recoveredIndices = recoveredIndices == null ? List.of() : List.copyOf(recoveredIndices);
    }
}

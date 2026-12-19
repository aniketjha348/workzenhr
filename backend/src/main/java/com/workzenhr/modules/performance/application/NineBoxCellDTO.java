package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * One cell of the 3×3 nine-box grid: performance box 1 (low) – 3 (high)
 * from the effective rating, potential box 1 (low) – 3 (high) from the HR
 * potential rating. Names are the employees placed in the cell.
 */
public record NineBoxCellDTO(
        int performanceBox,
        int potentialBox,
        String label,
        List<String> employeeNames
) {
}

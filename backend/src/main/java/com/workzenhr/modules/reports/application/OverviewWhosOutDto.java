package com.workzenhr.modules.reports.application;

/**
 * Local projection of the leave module's {@code WhosOutEntryDTO}
 * ({@code D:\hrms\src\modules\leave\types.ts}) for the overview "Who's out today"
 * list (max 10, {@code whosOutTotal} carries the full count). TODO: replace with
 * the leave module's read contract once it exists; never import it here.
 */
public record OverviewWhosOutDto(
        String employeeId, String name, String employeeCode, String leaveTypeName, String colorKey, String returnsOn) {
}

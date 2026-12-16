package com.workzenhr.platform.tenant;

/**
 * Assets-owned custody projection: how many assignments are still unreturned
 * for an employee (the F&F "assets not returned" counter).
 */
public interface AssetCustodyPort {

    /** Count of live assignments with no return timestamp. */
    long unreturnedAssignmentCount(String tenantId, String employeeId);
}

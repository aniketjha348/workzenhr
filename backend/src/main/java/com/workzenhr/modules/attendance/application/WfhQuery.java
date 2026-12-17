package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.WfhStatus;

/** List filters for {@link WfhService#listRequests}. */
public record WfhQuery(String scope, WfhStatus status, Integer page, Integer pageSize) {
}

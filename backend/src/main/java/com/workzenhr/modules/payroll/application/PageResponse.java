package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Payroll list envelope.
 *
 * <p>The payload list is serialized under BOTH {@code rows} and {@code items}:
 * every other backend module (and the frontend {@code ListResponse<T>} type)
 * uses {@code rows}, while payroll historically used {@code items} — which
 * crashed {@code PayslipsTab} (undefined rows) and counted the runs/loans
 * lists as empty whenever a caller read {@code rows}. Emitting both keys
 * keeps existing {@code items} readers working while aligning with the
 * workspace-wide contract.
 */
public record PageResponse<T>(
        @JsonProperty("rows") List<T> items, Integer page, Integer pageSize, Long total) {

    /** Alias reader for legacy {@code items} consumers. */
    @JsonProperty("items")
    public List<T> itemsAlias() {
        return items;
    }
}

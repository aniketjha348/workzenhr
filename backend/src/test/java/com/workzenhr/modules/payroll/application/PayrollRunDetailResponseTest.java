package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Task 13 (§7b H5-alias): the run-detail pager reads {@code totalPayslips}
 * on the FE while the canonical component is {@code total} — serialization
 * must emit BOTH keys (PageResponse rows/items dual-emit precedent), with
 * the canonical constructor/accessor unchanged.
 */
class PayrollRunDetailResponseTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializesBothTotalAndTotalPayslipsKeys() throws Exception {
        PayrollRunDetailResponse detail = new PayrollRunDetailResponse(null, List.of(), 1, 20, 42L);

        JsonNode node = mapper.readTree(mapper.writeValueAsString(detail));

        assertThat(node.get("total").asLong()).isEqualTo(42L);
        assertThat(node.get("totalPayslips").asLong()).isEqualTo(42L);
        assertThat(node.get("page").asInt()).isEqualTo(1);
        assertThat(node.get("pageSize").asInt()).isEqualTo(20);
    }

    @Test
    void aliasAccessorMirrorsCanonicalTotal() {
        PayrollRunDetailResponse detail = new PayrollRunDetailResponse(null, List.of(), 2, 10, 7L);

        assertThat(detail.total()).isEqualTo(7L);
        assertThat(detail.totalPayslipsAlias()).isEqualTo(7L);
    }

    @Test
    void nullTotalSerializesBothKeysAsNull() throws Exception {
        PayrollRunDetailResponse detail = new PayrollRunDetailResponse(null, List.of(), 1, 20, null);

        JsonNode node = mapper.readTree(mapper.writeValueAsString(detail));

        assertThat(node.get("total").isNull()).isTrue();
        assertThat(node.get("totalPayslips").isNull()).isTrue();
    }
}

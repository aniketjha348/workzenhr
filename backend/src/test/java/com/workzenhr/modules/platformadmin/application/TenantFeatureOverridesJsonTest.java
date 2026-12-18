package com.workzenhr.modules.platformadmin.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** SEC-02: stored per-tenant feature overrides are lenient to read and strict to write. */
class TenantFeatureOverridesJsonTest {

    @Test
    void parsesValidObject() {
        assertThat(TenantFeatureOverridesJson.parse("{\"attendance\":false,\"documents\":true}"))
                .containsExactlyInAnyOrderEntriesOf(Map.of("attendance", false, "documents", true));
    }

    @Test
    void nullBlankAndMalformedDegradeToNoOverrides() {
        assertThat(TenantFeatureOverridesJson.parse(null)).isEmpty();
        assertThat(TenantFeatureOverridesJson.parse(" ")).isEmpty();
        assertThat(TenantFeatureOverridesJson.parse("not-json")).isEmpty();
        assertThat(TenantFeatureOverridesJson.parse("[false]")).isEmpty();
        assertThat(TenantFeatureOverridesJson.parse("{}")).isEmpty();
    }

    @Test
    void parseDropsBlankKeysAndNullValues() {
        Map<String, Boolean> parsed = TenantFeatureOverridesJson
                .parse("{\" \":false,\"attendance\":null,\"payroll\":false}");
        assertThat(parsed).containsExactly(Map.entry("payroll", false));
    }

    @Test
    void writeSortsKeysAndTrimsForAStableDiff() {
        Map<String, Boolean> input = new LinkedHashMap<>();
        input.put(" payroll ", false);
        input.put("attendance", true);

        assertThat(TenantFeatureOverridesJson.write(input))
                .isEqualTo("{\"attendance\":true,\"payroll\":false}");
    }

    @Test
    void writeOfEmptyIsNull() {
        assertThat(TenantFeatureOverridesJson.write(null)).isNull();
        assertThat(TenantFeatureOverridesJson.write(Map.of())).isNull();
    }

    @Test
    void writeRejectsNullKeysOrValues() {
        Map<String, Boolean> nullValue = new LinkedHashMap<>();
        nullValue.put("attendance", null);
        assertThatThrownBy(() -> TenantFeatureOverridesJson.write(nullValue))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TenantFeatureOverridesJson.write(Map.of(" ", true)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

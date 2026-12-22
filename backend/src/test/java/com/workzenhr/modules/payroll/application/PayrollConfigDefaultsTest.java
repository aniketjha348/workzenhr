package com.workzenhr.modules.payroll.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The shipped default must match the code's documented fail-closed contract. */
class PayrollConfigDefaultsTest {

    @Test
    @SuppressWarnings("unchecked")
    void attendanceFeedFailClosedDefaultsToTrue() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.yml")) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> workzenhr = (Map<String, Object>) root.get("workzenhr");
            Map<String, Object> payroll = (Map<String, Object>) workzenhr.get("payroll");
            Map<String, Object> feed = (Map<String, Object>) payroll.get("attendance-feed");
            assertThat(feed.get("fail-closed"))
                    .isEqualTo("${WORKZENHR_PAYROLL_ATTENDANCE_FAIL_CLOSED:true}");
        }
    }
}

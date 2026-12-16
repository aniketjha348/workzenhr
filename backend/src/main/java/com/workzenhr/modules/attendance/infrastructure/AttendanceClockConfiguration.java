package com.workzenhr.modules.attendance.infrastructure;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Attendance-local {@link Clock} bean so the service implementations can take
 * a constructor-injected Clock (fixed in unit tests) while Spring resolves the
 * production UTC clock here. No other module is touched; if a shared Clock
 * bean appears later this bean should be dropped in its favour.
 */
@Configuration
public class AttendanceClockConfiguration {

    @Bean
    public Clock attendanceClock() {
        return Clock.systemUTC();
    }
}

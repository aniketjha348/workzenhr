package com.workzenhr.platform.worker.infrastructure;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling for the platform worker framework.
 *
 * <p>Kept worker-owned (rather than on the application class) so the
 * scheduling surface is discoverable next to {@link WorkerScheduler}, its
 * only consumer this wave. Note {@code @EnableScheduling} is application-
 * wide in effect: any future {@code @Scheduled} bean will be picked up by
 * the same scheduler infrastructure.
 */
@Configuration
@EnableScheduling
public class WorkerSchedulingConfiguration {
}

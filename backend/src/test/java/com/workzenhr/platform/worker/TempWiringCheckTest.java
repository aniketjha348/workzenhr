package com.workzenhr.platform.worker;

import com.workzenhr.platform.worker.application.DailyOpsJob;
import com.workzenhr.platform.worker.application.WorkerJobContext;
import com.workzenhr.platform.worker.application.WorkerJobPort;
import com.workzenhr.platform.worker.application.WorkerJobResult;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TEMPORARY wiring probe — deleted after verification. */
class TempWiringCheckTest {

    @Component
    static class FakeHandler implements WorkerJobPort {
        static final AtomicInteger INVOCATIONS = new AtomicInteger();

        @Override public String jobName() { return "fake"; }

        @Override public WorkerJobResult run(WorkerJobContext ctx) {
            INVOCATIONS.incrementAndGet();
            return WorkerJobResult.ok(jobName(), "ran");
        }
    }

    @Test
    void springWiresDailyOpsJobWithHandlerBeansExcludingItself() {
        FakeHandler.INVOCATIONS.set(0);
        try (var ctx = new AnnotationConfigApplicationContext(DailyOpsJob.class, FakeHandler.class)) {
            DailyOpsJob job = ctx.getBean(DailyOpsJob.class);
            WorkerJobResult result = job.run(
                    new WorkerJobContext("manual", Instant.now(), "probe-1"));
            assertTrue(result.success(), result.toString());
            assertEquals(1, FakeHandler.INVOCATIONS.get());
        }
    }
}

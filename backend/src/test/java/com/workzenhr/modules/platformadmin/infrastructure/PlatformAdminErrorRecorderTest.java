package com.workzenhr.modules.platformadmin.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.common.api.GlobalExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Recent-errors ring buffer + the shared exception handler's wiring into it. */
class PlatformAdminErrorRecorderTest {

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void ringBufferIsNewestFirstCappedAndDefaultsBlankFields() {
        InMemoryApiErrorRecorder recorder = new InMemoryApiErrorRecorder();
        for (int i = 0; i < 70; i++) {
            recorder.record("POST", "/api/v1/test/" + i, "INTERNAL", "failure " + i);
        }
        List<InMemoryApiErrorRecorder.Entry> recent = recorder.recent();
        assertEquals(InMemoryApiErrorRecorder.MAX_ENTRIES, recent.size());
        assertEquals("/api/v1/test/69", recent.get(0).path());
        assertEquals("failure 69", recent.get(0).message());
        assertEquals("/api/v1/test/10", recent.get(recent.size() - 1).path());
        assertTrue(recent.get(0).at() != null && !recent.get(0).at().isBlank());

        recorder.clear();
        recorder.record(null, null, " ", null);
        InMemoryApiErrorRecorder.Entry fallback = recorder.recent().get(0);
        assertEquals("", fallback.method());
        assertEquals("", fallback.path());
        assertEquals("INTERNAL", fallback.code());
        assertEquals("Unknown error", fallback.message());
    }

    @Test
    void unhandledExceptionIsRecordedWithRequestMethodAndPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/v1/tenant/employees/emp-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        InMemoryApiErrorRecorder recorder = new InMemoryApiErrorRecorder();
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        handler.setApiErrorRecorder(recorder);

        ResponseEntity<com.workzenhr.common.ApiResponse<Object>> response =
                handler.handleUnexpected(new IllegalStateException("db connection lost"));

        assertEquals(500, response.getStatusCode().value());
        List<InMemoryApiErrorRecorder.Entry> recent = recorder.recent();
        assertEquals(1, recent.size());
        assertEquals("PATCH", recent.get(0).method());
        assertEquals("/api/v1/tenant/employees/emp-1", recent.get(0).path());
        assertEquals("INTERNAL", recent.get(0).code());
        assertEquals("db connection lost", recent.get(0).message());
    }

    @Test
    void noticeHandlerStillWorksWithoutRecorderOrRequestContext() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ResponseEntity<com.workzenhr.common.ApiResponse<Object>> response =
                handler.handleUnexpected(new IllegalStateException("no request"));

        assertEquals(500, response.getStatusCode().value());
        assertEquals("INTERNAL_ERROR", response.getBody().errorCode());
    }
}

package com.workzenhr.modules.auth.api;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Field-telemetry sink for the frontend WebVitals beacon
 * (POST /api/v1/public/vitals). Samples are accepted and discarded: the
 * endpoint exists so browsers never surface a 404 beacon error, and so a
 * future RUM pipeline has a stable ingestion path. Covered by the public
 * rate-limit filter like the rest of /public/**.
 */
@RestController
@RequestMapping("/api/v1/public")
class PublicVitalsController {

    @PostMapping("/vitals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void vitals(@RequestBody(required = false) Map<String, Object> payload) {
        // Intentionally no persistence yet; see class javadoc.
    }
}

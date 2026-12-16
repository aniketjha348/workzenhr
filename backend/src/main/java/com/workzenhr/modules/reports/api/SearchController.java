package com.workzenhr.modules.reports.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.reports.application.GlobalSearchResultDto;
import com.workzenhr.modules.reports.application.GlobalSearchService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/tenant/search?q=} — global search (employees, announcements,
 * documents, job openings). TS source:
 * {@code D:\hrms\src\modules\reports\api\search\route.ts}
 * (via stub {@code src/app/api/v1/tenant/search/route.ts}).
 *
 * <p>Wave X: a tenant session is required; per-section permission gates
 * live in the service (employees section needs {@code employees:read},
 * jobs needs {@code recruitment:read}).
 */
@RestController
@RequestMapping("/api/v1/tenant/search")
public class SearchController {

    private final GlobalSearchService globalSearchService;
    private final CurrentUserProvider currentUserProvider;

    public SearchController(GlobalSearchService globalSearchService,
                            CurrentUserProvider currentUserProvider) {
        this.globalSearchService = globalSearchService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<GlobalSearchResultDto> search(
            @RequestParam(required = false, defaultValue = "") String q) {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(globalSearchService.search(q));
    }
}

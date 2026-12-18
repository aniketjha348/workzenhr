package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.billing.application.ConfirmRenewalRequest;
import com.workzenhr.modules.billing.application.RenewalOrderDTO;
import com.workzenhr.modules.billing.application.RepriceResultDTO;
import com.workzenhr.modules.billing.application.RenewSubscriptionResultDTO;
import com.workzenhr.modules.billing.application.SingleSubscriptionResponseDTO;
import com.workzenhr.modules.billing.application.SnapshotListResponseDTO;
import com.workzenhr.modules.billing.application.SubscriptionDTO;
import com.workzenhr.modules.billing.application.SubscriptionListQueryDTO;
import com.workzenhr.modules.billing.application.SubscriptionListResponseDTO;
import com.workzenhr.modules.billing.application.SubscriptionPatchRequest;
import com.workzenhr.modules.billing.application.SubscriptionService;
import com.workzenhr.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Platform subscriptions. TS source: {@code src/app/api/v1/platform/subscriptions}
 * (stubs to {@code modules/billing/api/subscriptions}); role gates are
 * SUPPORT (list, snapshots) / OPERATIONS (patch, renew, reprice), now
 * enforced via {@link CurrentUserProvider#requirePlatformUser(String)} at
 * the start of every handler (audit H-1).
 */
@RestController
@RequestMapping("/api/v1/platform/subscriptions")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final CurrentUserProvider currentUserProvider;

    public SubscriptionController(SubscriptionService subscriptionService,
                                  CurrentUserProvider currentUserProvider) {
        this.subscriptionService = subscriptionService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<SubscriptionListResponseDTO> listSubscriptions(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize) {
        currentUserProvider.requirePlatformUser("SUPPORT");
        int cappedPageSize = Math.min(pageSize, 100);
        SubscriptionListQueryDTO query = new SubscriptionListQueryDTO(status, search, page, cappedPageSize);
        return ApiResponse.ok(subscriptionService.listSubscriptions(query));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SingleSubscriptionResponseDTO> patchSubscription(
            @PathVariable String id,
            @Valid @RequestBody SubscriptionPatchRequest request) {
        currentUserProvider.requirePlatformUser("OPERATIONS");
        SubscriptionDTO subscription = subscriptionService.patchSubscription(id, request);
        return ApiResponse.ok(new SingleSubscriptionResponseDTO(subscription));
    }

    @PostMapping("/{id}/renew")
    public ApiResponse<RenewSubscriptionResultDTO> renewSubscription(@PathVariable String id) {
        currentUserProvider.requirePlatformUser("OPERATIONS");
        return ApiResponse.ok(subscriptionService.renewSubscription(id));
    }

    /** Prices a renewal server-side and opens a gateway order (PENDING invoice row). */
    @PostMapping("/{id}/renew/order")
    public ApiResponse<RenewalOrderDTO> createRenewalOrder(@PathVariable String id) {
        currentUserProvider.requirePlatformUser("OPERATIONS");
        return ApiResponse.ok(subscriptionService.createRenewalOrder(id));
    }

    /** Confirms checkout: signature + gateway payment verified, settled exactly once. */
    @PostMapping("/{id}/renew/confirm")
    public ApiResponse<RenewSubscriptionResultDTO> confirmRenewal(
            @PathVariable String id, @Valid @RequestBody ConfirmRenewalRequest request) {
        currentUserProvider.requirePlatformUser("OPERATIONS");
        return ApiResponse.ok(subscriptionService.confirmRenewal(id, request));
    }

    @PostMapping("/{id}/reprice")
    public ApiResponse<RepriceResultDTO> repriceSubscription(@PathVariable String id) {
        currentUserProvider.requirePlatformUser("OPERATIONS");
        return ApiResponse.ok(subscriptionService.repriceSubscription(id));
    }

    @GetMapping("/{id}/snapshots")
    public ApiResponse<SnapshotListResponseDTO> listSnapshots(@PathVariable String id) {
        currentUserProvider.requirePlatformUser("SUPPORT");
        return ApiResponse.ok(subscriptionService.listSnapshots(id));
    }
}

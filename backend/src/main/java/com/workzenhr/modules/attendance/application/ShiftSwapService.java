package com.workzenhr.modules.attendance.application;

/**
 * Shift swap / change requests (V13). Create is self-service for the session
 * employee; deciding is gated at the controller on
 * {@code attendance:manage_shifts} and guarded in the service against
 * self-decision (requester or target). Approval materialises single-day
 * EMPLOYEE assignments through the resolver's table.
 */
public interface ShiftSwapService {

    ShiftSwapDTO createSwap(SwapActorContext context, ShiftSwapCreateRequest request);

    ShiftSwapDTO decideSwap(SwapActorContext context, String id, ShiftSwapDecideRequest request);

    ShiftSwapListResponse listSwaps(SwapActorContext context, ShiftSwapQuery query);
}

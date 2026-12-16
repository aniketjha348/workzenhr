package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Wave BI seat enforcement: genuine limit + count checks via mocked repos/port. */
class SeatEnforcementServiceImplTest {

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private SubscriptionSnapshotRepository snapshotRepository;
    private EmployeeDirectoryPort employeeDirectoryPort;
    private SeatEnforcementServiceImpl service;

    @BeforeEach
    void setUp() {
        subscriptionRepository = Mockito.mock(SubscriptionRepository.class);
        planRepository = Mockito.mock(PlanRepository.class);
        snapshotRepository = Mockito.mock(SubscriptionSnapshotRepository.class);
        employeeDirectoryPort = Mockito.mock(EmployeeDirectoryPort.class);
        service = new SeatEnforcementServiceImpl(subscriptionRepository, planRepository,
                snapshotRepository, new SubscriptionPolicyServiceImpl(), employeeDirectoryPort);
    }

    private Subscription subscription(int seats) {
        Subscription sub = new Subscription();
        sub.setId("sub-1");
        sub.setTenantId("tenant-1");
        sub.setPlanId("plan-1");
        sub.setStatus("TRIAL");
        sub.setSeats(seats);
        return sub;
    }

    private Plan plan(int maxSeats, int maxEmployees) {
        Plan plan = new Plan();
        plan.setId("plan-1");
        plan.setMaxSeats(maxSeats);
        plan.setMaxEmployees(maxEmployees);
        return plan;
    }

    private void stubLimit(int seats, int planMaxEmployees, int snapshotMaxSeats) {
        when(subscriptionRepository.findByTenantId(any())).thenReturn(Optional.of(subscription(seats)));
        when(planRepository.findById(any())).thenReturn(Optional.of(plan(snapshotMaxSeats, planMaxEmployees)));
        if (snapshotMaxSeats >= 0) {
            SubscriptionSnapshot snap = new SubscriptionSnapshot();
            snap.setMaxSeats(snapshotMaxSeats);
            when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(any())).thenReturn(Optional.of(snap));
        } else {
            when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(any())).thenReturn(Optional.empty());
        }
    }

    @Test
    void noSubscriptionRowFailsOpenWithNullLimit() {
        when(subscriptionRepository.findByTenantId(any())).thenReturn(Optional.empty());
        assertThat(service.remainingSeats("tenant-1")).isNull();
        service.assertSeatAvailableInTx("tenant-1", 1);
    }

    @Test
    void remainingSeatsIsLimitMinusUsedAndNeverNegative() {
        stubLimit(5, 50, -1);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(2L);
        assertThat(service.remainingSeats("tenant-1")).isEqualTo(3);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(9L);
        assertThat(service.remainingSeats("tenant-1")).isZero();
    }

    @Test
    void atLimitThrowsSeatLimit403() {
        stubLimit(2, 50, -1);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(2L);
        assertThatThrownBy(() -> service.assertSeatAvailableInTx("tenant-1", 1))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.errorCode()).isEqualTo("SEAT_LIMIT");
                    assertThat(ex.status()).isEqualTo(403);
                });
    }

    @Test
    void snapshotCapBoundsPurchasedSeats() {
        // seats=10, snapshot maxSeats=4 -> effective limit min(10,4)=4.
        stubLimit(10, 50, 4);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(4L);
        assertThat(service.remainingSeats("tenant-1")).isZero();
        assertThatThrownBy(() -> service.assertSeatAvailable("tenant-1", 1))
                .isInstanceOf(BusinessException.class);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(3L);
        assertThat(service.remainingSeats("tenant-1")).isEqualTo(1);
    }

    @Test
    void belowLimitPasses() {
        stubLimit(3, 50, -1);
        when(employeeDirectoryPort.countActiveEmployees(any())).thenReturn(2L);
        service.assertSeatAvailable("tenant-1", 1);
    }
}

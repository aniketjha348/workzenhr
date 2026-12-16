package com.workzenhr.modules.payroll.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import jakarta.persistence.LockModeType;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Lock;

/**
 * The leave overdraw fix depends on the balance read actually acquiring a
 * row lock. A plain {@code findBy...} (which {@code LeaveRequestServiceImpl}
 * used before the fix) has no {@link Lock} annotation and silently allows
 * concurrent readers to overwrite each other, so the annotation is the
 * mechanism under test. This is a contract check on the repository; the
 * serialization itself is a database behaviour verified by the integration
 * suite, not by this unit test.
 */
class LeaveBalanceLockQueryTest {

    @Test
    void findForUpdateTakesAPessimisticWriteLock() throws NoSuchMethodException {
        Method method = LeaveBalanceRepository.class.getMethod("findForUpdate",
                String.class, String.class, String.class, Integer.class);

        Lock lock = method.getAnnotation(Lock.class);

        assertThat(lock).as("findForUpdate must be locked; an unlocked read reintroduces the overdraw race")
                .isNotNull();
        assertThat(lock.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void ordinaryLookupStaysUnlocked() throws NoSuchMethodException {
        Method unlocked = LeaveBalanceRepository.class.getMethod(
                "findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear",
                String.class, String.class, String.class, Integer.class);

        assertThat(unlocked.getAnnotation(Lock.class)).isNull();
        assertThat(LeaveBalance.class.getDeclaredFields())
                .as("balances are serialized by the row lock, not optimistic versioning")
                .noneMatch(f -> f.getName().equals("version"));
    }
}

package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Spring Data port of {@code employee.repository.server.ts} (employees-owned reads/writes). */
@Repository
public interface EmployeeRepository extends JpaRepository<Employee, String> {

    Optional<Employee> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /**
     * Pessimistic row lock for employee-owned allowance reservations. This
     * serializes concurrent WFH submissions for the same tenant employee.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Employee e where e.id = :employeeId and e.tenantId = :tenantId "
            + "and e.deletedAt is null")
    Optional<Employee> lockForWfhRequest(
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId);

    /** Directory port batch lookup: live rows of one tenant only. */
    List<Employee> findByIdInAndTenantIdAndDeletedAtIsNull(Iterable<String> ids, String tenantId);

    /** Direct reports of a manager (tenant-scoped, soft-deleted excluded). */
    List<Employee> findByTenantIdAndManagerIdAndDeletedAtIsNull(String tenantId, String managerId);

    /** Directory port stats: live rows of one tenant only. */
    long countByTenantIdAndDeletedAtIsNull(String tenantId);

    /** Restore flow only: the soft-deleted row (every other read filters deletedAt). */
    Optional<Employee> findByIdAndTenantIdAndDeletedAtIsNotNull(String id, String tenantId);

    Page<Employee> findByTenantIdAndDeletedAtIsNull(String tenantId, Pageable pageable);

    List<Employee> findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(String tenantId);

    /** Org-chart rows: non-EXITED employees ordered by department then name. */
    List<Employee> findByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotOrderByDepartmentIdAscFirstNameAscLastNameAsc(
            String tenantId, String employmentStatus);

    /** Picker rows (salary-free projection is applied by the service). */
    List<Employee> findByTenantIdAndDeletedAtIsNullAndEmploymentStatusOrderByFirstNameAscLastNameAsc(
            String tenantId, String employmentStatus, Pageable pageable);

    List<Employee> findByTenantIdAndDeletedAtIsNullAndEmploymentStatusOrderByFirstNameAscLastNameAsc(
            String tenantId, String employmentStatus);

    long countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(
            String tenantId, String employmentStatus, String departmentId);

    long countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDesignationId(
            String tenantId, String employmentStatus, String designationId);

    long countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndLocationId(
            String tenantId, String employmentStatus, String locationId);

    long countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNot(String tenantId, String employmentStatus);

    /** Duplicate-email guard (create/patch/import): case-insensitive, per tenant, non-deleted only. */
    boolean existsByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(String tenantId, String email);

    /** Live employee by email within a tenant (self-serve owner provisioning idempotency). */
    Optional<Employee> findByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(String tenantId, String email);

    boolean existsByTenantIdAndEmailIgnoreCaseAndIdNotAndDeletedAtIsNull(String tenantId, String email, String id);

    /** Duplicate-code guard: the (tenant_id, employee_code) unique constraint spans soft-deleted rows too. */
    boolean existsByTenantIdAndEmployeeCode(String tenantId, String employeeCode);

    /** Biometric code resolution (EmployeeIdentificationPort): live rows only. */
    Optional<Employee> findByTenantIdAndEmployeeCodeAndDeletedAtIsNull(String tenantId, String employeeCode);

    /**
     * Status-guarded probation confirmation (PROBATION -> ACTIVE). Returns 1
     * only when this statement performed the transition, so concurrent
     * confirmations cannot both succeed.
     */
    @Modifying(clearAutomatically = true)
    @Query("update Employee e set e.employmentStatus = 'ACTIVE', e.confirmedAt = :confirmedAt, "
            + "e.updatedAt = :now where e.id = :employeeId and e.tenantId = :tenantId "
            + "and e.employmentStatus = 'PROBATION' and e.deletedAt is null")
    int confirmProbation(@Param("tenantId") String tenantId,
                         @Param("employeeId") String employeeId,
                         @Param("confirmedAt") java.time.Instant confirmedAt,
                         @Param("now") java.time.Instant now);

    /** Import duplicate-email seed set: non-deleted tenant emails (already lower-cased by writers). */
    @Query("select e.email from Employee e where e.tenantId = :tenantId and e.deletedAt is null and e.email is not null")
    List<String> findAllEmailsByTenantId(@Param("tenantId") String tenantId);

    /** Picker rows (TS employee-query options): first/last/code search, optional status, name order. */
    @Query("select e from Employee e where e.tenantId = :tenantId and e.deletedAt is null "
            + "and (:status is null or e.employmentStatus = :status) "
            + "and (:search is null or lower(e.firstName) like lower(concat('%', cast(:search as string), '%')) "
            + "or lower(e.lastName) like lower(concat('%', cast(:search as string), '%')) "
            + "or lower(e.employeeCode) like lower(concat('%', cast(:search as string), '%')))")
    List<Employee> findEmployeeOptions(@Param("tenantId") String tenantId,
                                       @Param("search") String search,
                                       @Param("status") String status,
                                       Pageable pageable);

    /** All codes in tenant (incl. soft-deleted) for nextEmployeeCode generation. */
    @Query("select e.employeeCode from Employee e where e.tenantId = :tenantId")
    List<String> findAllEmployeeCodesByTenantId(@Param("tenantId") String tenantId);

    /** Directory search across first/last name, email and code (case-insensitive contains). */
    @Query("select e from Employee e where e.tenantId = :tenantId and e.deletedAt is null "
            + "and (:departmentId is null or e.departmentId = :departmentId) "
            + "and (:status is null or e.employmentStatus = :status) "
            + "and (:employmentType is null or e.employmentType = :employmentType) "
            + "and (:search is null or lower(e.firstName) like lower(concat('%', cast(:search as string), '%')) "
            + "or lower(e.lastName) like lower(concat('%', cast(:search as string), '%')) "
            + "or lower(e.email) like lower(concat('%', cast(:search as string), '%')) "
            + "or lower(e.employeeCode) like lower(concat('%', cast(:search as string), '%')))")
    Page<Employee> findDirectory(@Param("tenantId") String tenantId,
                                 @Param("search") String search,
                                 @Param("departmentId") String departmentId,
                                 @Param("status") String status,
                                 @Param("employmentType") String employmentType,
                                 Pageable pageable);
}

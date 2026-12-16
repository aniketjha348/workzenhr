package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricDeviceModel;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Global catalogue reads (no tenant scope — public vendor data, read-all RLS policy). */
@Repository
public interface BiometricDeviceModelRepository extends JpaRepository<BiometricDeviceModel, String> {

    List<BiometricDeviceModel> findAllByOrderByVendorAscModelAsc();
}

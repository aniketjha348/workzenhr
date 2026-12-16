package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingCsvRequest;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingDto;
import com.workzenhr.modules.attendance.biometric.application.BiometricDtos.MappingUpsertRequest;
import java.util.List;

/** Employee mapping: manual + CSV bulk + history (Wave BF). Tenant from the session actor only. */
public interface BiometricMappingService {

    List<MappingDto> listMappings(BiometricActorContext context, String deviceId);

    /** Creates or reassigns the current mapping for (device, deviceEmployeeCode); history preserved. */
    MappingDto upsertMapping(BiometricActorContext context, MappingUpsertRequest request);

    /** Bulk CSV import; intra-batch duplicates and unknown codes are reported, never silently applied. */
    BiometricDtos.MappingCsvResult importCsv(BiometricActorContext context, MappingCsvRequest request);

    /** Full history (including closed rows) for one device code. */
    List<MappingDto> mappingHistory(BiometricActorContext context, String deviceId, String deviceEmployeeCode);

    /** Removes the current mapping (closes the row; history kept). */
    void removeMapping(BiometricActorContext context, String deviceId, String deviceEmployeeCode);
}

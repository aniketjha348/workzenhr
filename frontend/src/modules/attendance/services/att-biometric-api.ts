// WorkZen HR — Attendance biometric device endpoints (pure functions).
//
// Mirrors backend BiometricDtos.java via the wire types in
// ui/biometric-types.ts (type-only import + the shared base path constant).

import { api } from "@/shared/middleware/client-api.client";
import { BIOMETRIC_BASE } from "@/modules/attendance/ui/biometric-types";
import type {
  AttendanceEventDto,
  ConnectorDto,
  DashboardDto,
  DeviceDto,
  DeviceModelDto,
  MappingCsvResult,
  MappingDto,
  TokenMintedDto,
} from "@/modules/attendance/ui/biometric-types";

export interface BiometricDeviceWriteBody {
  modelId: string;
  serialNumber: string;
  label: string | null;
  locationLabel: string | null;
  ipAddress: string | null;
  port: number | null;
  connectorId: string | null;
  punchPolicy: string;
  autoMapByEmployeeCode: boolean;
}

export interface BiometricMappingWriteBody {
  deviceId: string;
  deviceEmployeeCode: string;
  employeeId: string;
  note: string | null;
}

export interface BiometricCsvRow {
  deviceEmployeeCode: string;
  employeeCode: string;
  note: string | null;
}

export interface TestConnectionResult {
  status: string;
  message: string;
}

// ---------- reads ----------

export function fetchBiometricDashboard() {
  return api.get<DashboardDto>(`${BIOMETRIC_BASE}/dashboard`);
}

export function fetchBiometricModels() {
  return api.get<DeviceModelDto[]>(`${BIOMETRIC_BASE}/models`);
}

export function fetchBiometricDevices() {
  return api.get<DeviceDto[]>(`${BIOMETRIC_BASE}/devices`);
}

export function fetchBiometricConnectors() {
  return api.get<ConnectorDto[]>(`${BIOMETRIC_BASE}/connectors`);
}

export function fetchBiometricFailedEvents() {
  return api.get<AttendanceEventDto[]>(`${BIOMETRIC_BASE}/events/failed?limit=50`);
}

export function fetchBiometricUnmappedEvents() {
  return api.get<AttendanceEventDto[]>(`${BIOMETRIC_BASE}/events/unmapped?limit=50`);
}

export function fetchBiometricMappings(deviceId: string) {
  return api.get<MappingDto[]>(`${BIOMETRIC_BASE}/mappings?deviceId=${encodeURIComponent(deviceId)}`);
}

// ---------- writes ----------

export function createBiometricDevice(body: BiometricDeviceWriteBody) {
  return api.post(`${BIOMETRIC_BASE}/devices`, body);
}

export function testBiometricConnection(deviceId: string) {
  return api.post<TestConnectionResult>(`${BIOMETRIC_BASE}/devices/${deviceId}/test-connection`, {});
}

export function disableBiometricDevice(deviceId: string) {
  return api.post(`${BIOMETRIC_BASE}/devices/${deviceId}/disable`, {});
}

export function createBiometricConnector(name: string) {
  return api.post(`${BIOMETRIC_BASE}/connectors`, { name: name.trim() });
}

export function mintConnectorToken(connectorId: string, rotate: boolean) {
  return api.post<TokenMintedDto>(
    `${BIOMETRIC_BASE}/connectors/${connectorId}/${rotate ? "rotate-token" : "mint-token"}`,
    {}
  );
}

export function revokeBiometricConnector(connectorId: string) {
  return api.post(`${BIOMETRIC_BASE}/connectors/${connectorId}/revoke`, {});
}

export function createBiometricMapping(body: BiometricMappingWriteBody) {
  return api.post(`${BIOMETRIC_BASE}/mappings`, body);
}

export function importBiometricMappings(deviceId: string, rows: BiometricCsvRow[]) {
  return api.post<MappingCsvResult>(`${BIOMETRIC_BASE}/mappings/import`, { deviceId, rows });
}

export function deleteBiometricMapping(deviceId: string, deviceEmployeeCode: string) {
  return api.del(
    `${BIOMETRIC_BASE}/mappings?deviceId=${encodeURIComponent(deviceId)}&deviceEmployeeCode=${encodeURIComponent(deviceEmployeeCode)}`
  );
}

export function reprocessAttendanceEvent(eventId: string) {
  return api.post(`${BIOMETRIC_BASE}/events/${eventId}/reprocess`, {});
}

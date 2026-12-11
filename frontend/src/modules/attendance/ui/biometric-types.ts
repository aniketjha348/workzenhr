// Biometric admin tab (Wave BF) — wire types mirroring the backend DTOs in
// modules/attendance/biometric/application/BiometricDtos.java. The device
// surface is machine-only (connector token) and never called from here.

export interface DeviceModelDto {
  id: string;
  vendor: string;
  model: string;
  protocol: string;
  supportedMethods: string | null;
  firmwareSupport: string | null;
  verificationStatus: string;
  notes: string | null;
}

export interface DeviceDto {
  id: string;
  tenantId: string;
  modelId: string;
  vendor: string | null;
  model: string | null;
  protocol: string | null;
  verificationStatus: string | null;
  connectorId: string | null;
  serialNumber: string;
  label: string | null;
  locationLabel: string | null;
  ipAddress: string | null;
  port: number | null;
  status: string | null;
  punchPolicy: string | null;
  autoMapByEmployeeCode: boolean;
  capabilities: string | null;
  lastSeenAt: string | null;
  lastSyncAt: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface ConnectorDto {
  id: string;
  tenantId: string;
  name: string;
  version: string | null;
  status: string | null;
  hasToken: boolean;
  tokenRotatedAt: string | null;
  lastSeenAt: string | null;
  pollIntervalSeconds: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface TokenMintedDto {
  connectorId: string;
  token: string;
  rotatedAt: string | null;
}

export interface MappingDto {
  id: string;
  tenantId: string;
  deviceId: string;
  deviceEmployeeCode: string;
  employeeId: string;
  employeeName: string | null;
  employeeCode: string | null;
  source: string | null;
  validFrom: string | null;
  validTo: string | null;
  note: string | null;
  createdAt: string | null;
}

export interface AttendanceEventDto {
  id: string;
  tenantId: string;
  rawEventId: string;
  deviceId: string;
  employeeId: string | null;
  deviceEmployeeCode: string;
  occurredAt: string | null;
  eventType: string | null;
  verificationMethod: string | null;
  status: string | null;
  rejectReason: string | null;
  attendanceRecordId: string | null;
  interpreterVersion: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface CheckpointDto {
  id: string;
  connectorId: string;
  deviceId: string;
  lastEventAt: string | null;
  eventsReceived: number;
  eventsApplied: number;
  lastError: string | null;
  updatedAt: string | null;
}

export interface DashboardDto {
  totalDevices: number;
  connectedDevices: number;
  disconnectedDevices: number;
  attentionDevices: number;
  lastSyncAt: string | null;
  appliedEvents: number;
  failedEvents: number;
  pendingEvents: number;
  unmappedEvents: number;
  conflictEvents: number;
  totalConnectors: number;
}

export interface TestConnectionDto {
  deviceId: string;
  status: string;
  protocol: string | null;
  verificationStatus: string | null;
  message: string;
}

export interface MappingCsvResult {
  imported: number;
  errors: string[];
  mappings: MappingDto[];
}

export interface EmployeeOption {
  id: string;
  name: string;
  code: string;
}

export const BIOMETRIC_BASE = "/api/v1/tenant/attendance/biometric";

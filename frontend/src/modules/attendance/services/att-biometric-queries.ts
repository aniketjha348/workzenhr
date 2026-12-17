"use client";

// WorkZen HR — Attendance biometric queries + mutations.
//
// Same conventions as att-queries.ts: keys from att-keys.ts, one invalidation
// root (`attendanceKeys.biometricRoot()`), domain toasts here, UI state
// (dialog open/close, shown token) via callbacks.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { attendanceKeys } from "./att-keys";
import * as bioApi from "./att-biometric-api";
import type {
  BiometricCsvRow,
  BiometricDeviceWriteBody,
  BiometricMappingWriteBody,
} from "./att-biometric-api";
import type { TokenMintedDto } from "@/modules/attendance/ui/biometric-types";

type SuccessOptions = { onSuccess?: () => void };

// ---------- queries ----------

export function useBiometricDashboard() {
  return useQuery({ queryKey: attendanceKeys.biometricDashboard(), queryFn: bioApi.fetchBiometricDashboard });
}

export function useBiometricModels() {
  return useQuery({ queryKey: attendanceKeys.biometricModels(), queryFn: bioApi.fetchBiometricModels });
}

export function useBiometricDevices() {
  return useQuery({ queryKey: attendanceKeys.biometricDevices(), queryFn: bioApi.fetchBiometricDevices });
}

export function useBiometricConnectors() {
  return useQuery({ queryKey: attendanceKeys.biometricConnectors(), queryFn: bioApi.fetchBiometricConnectors });
}

export function useBiometricFailedEvents() {
  return useQuery({
    queryKey: attendanceKeys.biometricFailedEvents(),
    queryFn: bioApi.fetchBiometricFailedEvents,
  });
}

export function useBiometricUnmappedEvents() {
  return useQuery({
    queryKey: attendanceKeys.biometricUnmappedEvents(),
    queryFn: bioApi.fetchBiometricUnmappedEvents,
  });
}

export function useBiometricMappings(deviceId: string | undefined) {
  return useQuery({
    queryKey: attendanceKeys.biometricMappings(deviceId ?? "none"),
    queryFn: () => bioApi.fetchBiometricMappings(deviceId ?? ""),
    enabled: !!deviceId,
  });
}

// ---------- mutations ----------

function useInvalidateBiometric() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: attendanceKeys.biometricRoot() });
}

export function useCreateBiometricDevice({ onSuccess }: SuccessOptions = {}) {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (body: BiometricDeviceWriteBody) => bioApi.createBiometricDevice(body),
    onSuccess: () => {
      toast.success("Device registered.");
      onSuccess?.();
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useTestBiometricConnection() {
  return useMutation({
    mutationFn: (deviceId: string) => bioApi.testBiometricConnection(deviceId),
    onSuccess: (res) => toast(res.message),
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDisableBiometricDevice() {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (deviceId: string) => bioApi.disableBiometricDevice(deviceId),
    onSuccess: () => {
      toast.success("Device disabled. Its events will be rejected at ingestion.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useCreateBiometricConnector({ onSuccess }: SuccessOptions = {}) {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (name: string) => bioApi.createBiometricConnector(name),
    onSuccess: () => {
      toast.success("Connector created. Mint a token to connect it.");
      onSuccess?.();
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useMintConnectorToken({
  onSuccess,
}: { onSuccess?: (token: TokenMintedDto) => void } = {}) {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (args: { connectorId: string; rotate: boolean }) =>
      bioApi.mintConnectorToken(args.connectorId, args.rotate),
    onSuccess: (res) => {
      onSuccess?.(res);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useRevokeBiometricConnector() {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (connectorId: string) => bioApi.revokeBiometricConnector(connectorId),
    onSuccess: () => {
      toast.success("Connector revoked. Its token no longer authenticates.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useSaveBiometricMapping({ onSuccess }: SuccessOptions = {}) {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (body: BiometricMappingWriteBody) => bioApi.createBiometricMapping(body),
    onSuccess: () => {
      toast.success("Mapping saved.");
      onSuccess?.();
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useImportBiometricMappings({ onSuccess }: SuccessOptions = {}) {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (args: { deviceId: string; rows: BiometricCsvRow[] }) =>
      bioApi.importBiometricMappings(args.deviceId, args.rows),
    onSuccess: (res) => {
      toast.success(`Imported ${res.imported} mapping(s).`);
      if (res.errors.length > 0) {
        toast.error(`${res.errors.length} row(s) skipped: ${res.errors[0]}`);
      }
      onSuccess?.();
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteBiometricMapping() {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (m: { deviceId: string; deviceEmployeeCode: string }) =>
      bioApi.deleteBiometricMapping(m.deviceId, m.deviceEmployeeCode),
    onSuccess: () => {
      toast.success("Mapping removed. Future punches from that code will be UNMAPPED.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useReprocessAttendanceEvent() {
  const invalidate = useInvalidateBiometric();
  return useMutation({
    mutationFn: (eventId: string) => bioApi.reprocessAttendanceEvent(eventId),
    onSuccess: () => {
      toast.success("Event reprocessed.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

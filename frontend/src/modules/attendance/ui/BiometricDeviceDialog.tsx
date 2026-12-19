"use client";

// Biometric device create dialog (Wave BF). Pick a catalogue model (vendor +
// model, with its verification status shown honestly — PENDING vendors are
// labelled "not lab-verified yet"), enter the serial number, optional
// connector link, punch policy and auto-map flag.

import { useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { MethodChips } from "./biometric-methods";
import type { ConnectorDto, DeviceModelDto } from "./biometric-types";

export interface DeviceForm {
  modelId: string;
  serialNumber: string;
  label: string;
  locationLabel: string;
  ipAddress: string;
  port: string;
  connectorId: string;
  punchPolicy: string;
  autoMapByEmployeeCode: boolean;
}

const EMPTY_DEVICE_FORM: DeviceForm = {
  modelId: "",
  serialNumber: "",
  label: "",
  locationLabel: "",
  ipAddress: "",
  port: "",
  connectorId: "",
  punchPolicy: "FIRST_IN_THEN_OUT",
  autoMapByEmployeeCode: false,
};

export function verificationBadge(status: string | null | undefined): { text: string; className: string } {
  if (status === "SIMULATOR_VERIFIED") {
    return { text: "Simulator-verified", className: "bg-success/15 text-success dark:text-success" };
  }
  if (status === "PROTOCOL_DOCUMENTED") {
    return { text: "Protocol documented", className: "bg-info/15 text-info dark:text-info" };
  }
  return { text: "Not lab-verified", className: "bg-warning/15 text-warning dark:text-warning" };
}

export function BiometricDeviceDialog({
  open,
  onOpenChange,
  models,
  connectors,
  modelsUnavailable,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  models: DeviceModelDto[];
  connectors: ConnectorDto[];
  /** B2: models query failed — the select would otherwise look merely empty. */
  modelsUnavailable?: boolean;
  loading: boolean;
  onSave: (form: DeviceForm) => void;
}) {
  const [form, setForm] = useState<DeviceForm>(EMPTY_DEVICE_FORM);
  // Dirty baseline for the discard guard: the blank form as seeded on open.
  const [baseline, setBaseline] = useState(() => JSON.stringify(EMPTY_DEVICE_FORM));
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(EMPTY_DEVICE_FORM);
      setBaseline(JSON.stringify(EMPTY_DEVICE_FORM));
    }
  }
  const dirty = JSON.stringify(form) !== baseline;

  const selectedModel = models.find((m) => m.id === form.modelId);
  const valid = form.modelId !== "" && form.serialNumber.trim().length > 0;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Register biometric device"
      description="Register the physical terminal and, when a connector already exists, link it now. Connector-on-LAN only — never expose the device to the public internet."
      maxWidth="lg"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="bio-device-model">Device model</Label>
            <Select value={form.modelId || undefined} onValueChange={(v) => setForm({ ...form, modelId: v })}>
              <SelectTrigger id="bio-device-model">
                <SelectValue placeholder="Select vendor / model" />
              </SelectTrigger>
              <SelectContent>
                {models.map((m) => (
                  <SelectItem key={m.id} value={m.id}>
                    {m.vendor} — {m.model} ({m.protocol})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {modelsUnavailable && (
              <p className="text-xs text-muted-foreground">Couldn't load device models.</p>
            )}
            {selectedModel && (
              <div className="space-y-1.5">
              <p className="text-xs text-muted-foreground">
                <span className={`mr-1.5 inline-flex items-center rounded-full px-2 py-0.5 text-2xs font-medium ${verificationBadge(selectedModel.verificationStatus).className}`}>
                  {verificationBadge(selectedModel.verificationStatus).text}
                </span>
                {selectedModel.verificationStatus === "SIMULATOR_VERIFIED"
                  ? "Generic push contract proven with the simulator — not physical hardware."
                  : selectedModel.verificationStatus === "PROTOCOL_DOCUMENTED"
                    ? `Official-protocol receiver implemented (not lab-verified). Set the device server URL to ${typeof window !== "undefined" ? window.location.origin : ""}${selectedModel.protocol === "ADMS_PUSH" ? "/iclock" : selectedModel.id === "bio-model-hikvision-isapi" ? "/api/v1/vendors/<connector-token>/hikvision/events?serial=" + (form.serialNumber.trim() || "<serial>") : "/api/v1/vendors/<connector-token>"} — better: use the prefixed token URL where the firmware allows it.`
                    : "This vendor/model has not completed lab verification. Registering is allowed; compatibility claims are not made."}
              </p>
              <div className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
                <span>Supported methods:</span>
                <MethodChips methods={selectedModel.supportedMethods} emptyText="Not documented yet" />
              </div>
              </div>
            )}
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="bio-device-serial">Serial number</Label>
              <Input
                id="bio-device-serial"
                value={form.serialNumber}
                onChange={(e) => setForm({ ...form, serialNumber: e.target.value })}
                placeholder="e.g. K40-2026-001"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="bio-device-label">Label</Label>
              <Input
                id="bio-device-label"
                value={form.label}
                onChange={(e) => setForm({ ...form, label: e.target.value })}
                placeholder="e.g. Main gate"
              />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="bio-device-location">Location</Label>
              <Input id="bio-device-location" value={form.locationLabel} onChange={(e) => setForm({ ...form, locationLabel: e.target.value })} placeholder="e.g. HQ lobby" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="bio-device-connector">Connector (optional)</Label>
              <Select value={form.connectorId || undefined} onValueChange={(v) => setForm({ ...form, connectorId: v })}>
                <SelectTrigger id="bio-device-connector">
                  <SelectValue placeholder="Link later" />
                </SelectTrigger>
                <SelectContent>
                  {connectors.map((c) => (
                    <SelectItem key={c.id} value={c.id}>
                      {c.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="bio-device-policy">Punch policy</Label>
            <Select value={form.punchPolicy} onValueChange={(v) => setForm({ ...form, punchPolicy: v })}>
              <SelectTrigger id="bio-device-policy">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="FIRST_IN_THEN_OUT">First punch in, second out</SelectItem>
                <SelectItem value="ALTERNATING">Alternating in/out</SelectItem>
                <SelectItem value="EXPLICIT_ONLY">Vendor must say in/out (explicit only)</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <label className="flex items-center justify-between rounded-md border bg-card px-3 py-2.5">
            <span className="text-sm">
              <span className="font-medium">Auto-map by employee code</span>
              <span className="block text-xs text-muted-foreground">
                Resolve the device code directly against Workzen employee codes when no mapping exists.
              </span>
            </span>
            <Switch checked={form.autoMapByEmployeeCode} onCheckedChange={(v) => setForm({ ...form, autoMapByEmployeeCode: v })} />
          </label>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>Register device</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}

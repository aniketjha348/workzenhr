"use client";

// Shared custom-audience control (#117): pick DEPARTMENT / LOCATION /
// DESIGNATION targets once and reuse the same value shape in the announcement
// composer, poll dialog and survey dialog. Organization rows come from the
// existing /api/v1/tenant/organization endpoint (org:read).

import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, Users, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { AudienceTargetDTO } from "@/modules/communications/types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import {
  addAudienceTarget,
  AUDIENCE_TARGET_TYPES,
  describeAudienceTarget,
  removeAudienceTarget,
  type AudienceTargetType,
} from "./audience";

interface OrganizationData {
  departments?: { id: string; name: string }[];
  locations?: { id: string; name: string }[];
  designations?: { id: string; title: string }[];
}

export function AudiencePicker({
  value,
  onChange,
  idPrefix = "audience",
  disabled = false,
}: {
  value: AudienceTargetDTO[];
  onChange: (next: AudienceTargetDTO[]) => void;
  idPrefix?: string;
  disabled?: boolean;
}) {
  const permissions = usePermissions();
  const canReadOrg = hasPerm(permissions, "org:read");
  const [type, setType] = useState<AudienceTargetType>("DEPARTMENT");
  const [targetId, setTargetId] = useState("");

  const orgQ = useQuery({
    queryKey: ["organization", "audience-picker"],
    queryFn: ({ signal }) => api.get<OrganizationData>("/api/v1/tenant/organization", signal),
    enabled: canReadOrg,
    staleTime: 5 * 60_000,
  });

  const options = useMemo(() => {
    const data = orgQ.data;
    if (!data) return [] as { id: string; name: string }[];
    if (type === "DEPARTMENT") {
      return (data.departments ?? []).map((d) => ({ id: d.id, name: d.name }));
    }
    if (type === "LOCATION") {
      return (data.locations ?? []).map((l) => ({ id: l.id, name: l.name }));
    }
    return (data.designations ?? []).map((d) => ({ id: d.id, name: d.title }));
  }, [orgQ.data, type]);

  const names = useMemo(
    () => ({
      DEPARTMENT: Object.fromEntries((orgQ.data?.departments ?? []).map((d) => [d.id, d.name])),
      LOCATION: Object.fromEntries((orgQ.data?.locations ?? []).map((l) => [l.id, l.name])),
      DESIGNATION: Object.fromEntries((orgQ.data?.designations ?? []).map((d) => [d.id, d.title])),
    }),
    [orgQ.data],
  );

  const add = () => {
    onChange(addAudienceTarget(value, { targetType: type, targetId }));
    setTargetId("");
  };

  return (
    <div className="space-y-2">
      <Label className="text-xs text-muted-foreground">Audience targets</Label>
      {!canReadOrg ? (
        <p className="text-xs text-muted-foreground">
          You need organization read access to target a custom audience.
        </p>
      ) : orgQ.isLoading ? (
        <p className="text-xs text-muted-foreground">Loading organization…</p>
      ) : orgQ.isError ? (
        <div className="flex items-center gap-2" role="alert">
          <p className="text-xs text-destructive">Could not load the organization.</p>
          <Button type="button" variant="outline" size="sm" onClick={() => orgQ.refetch()}>
            Try again
          </Button>
        </div>
      ) : (
        <div className="flex flex-col gap-2 sm:flex-row">
          <Select
            value={type}
            onValueChange={(next) => {
              setType(next as AudienceTargetType);
              setTargetId("");
            }}
            disabled={disabled}
          >
            <SelectTrigger
              id={`${idPrefix}-type`}
              aria-label="Audience target type"
              className="w-full sm:w-40"
            >
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {AUDIENCE_TARGET_TYPES.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select value={targetId} onValueChange={setTargetId} disabled={disabled || options.length === 0}>
            <SelectTrigger
              id={`${idPrefix}-target`}
              aria-label="Audience target"
              className="w-full flex-1"
            >
              <SelectValue placeholder={options.length === 0 ? "Nothing to target" : "Select…"} />
            </SelectTrigger>
            <SelectContent>
              {options.map((option) => (
                <SelectItem key={option.id} value={option.id}>
                  {option.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="shrink-0"
            onClick={add}
            disabled={disabled || !targetId || value.length >= 20}
          >
            <Plus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Add
          </Button>
        </div>
      )}

      {value.length > 0 ? (
        <ul className="flex flex-wrap gap-1.5" aria-label="Selected audience targets">
          {value.map((target) => (
            <li key={`${target.targetType}:${target.targetId}`}>
              <Badge variant="secondary" className="gap-1 pr-1">
                <Users className="h-3 w-3" aria-hidden="true" />
                {describeAudienceTarget(target, names)}
                <button
                  type="button"
                  className="rounded-full p-0.5 hover:bg-background/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  onClick={() => onChange(removeAudienceTarget(value, target))}
                  aria-label={`Remove ${describeAudienceTarget(target, names)}`}
                  disabled={disabled}
                >
                  <X className="h-3 w-3" aria-hidden="true" />
                </button>
              </Badge>
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-xs text-muted-foreground">
          No targets yet. Everyone in the workspace sees this unless you add targets.
        </p>
      )}
    </div>
  );
}

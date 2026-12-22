"use client";

// Default roles accordion (Roles tab) — extracted verbatim from `RolesTab`
// in `SettingsPage.tsx`.
import { PERMISSION_CATALOG } from "@/shared/permissions/permissions";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion";
import type { RolesPayload } from "./settings-types";

export function DefaultRolesSection({ defaults }: { defaults: RolesPayload["defaults"] }) {
  return (
    <section className="space-y-3">
      <h2 className="text-sm font-semibold">Default roles</h2>
      <Card className="p-0 shadow-xs">
        <CardContent className="p-2 sm:p-4">
          <Accordion type="multiple" className="w-full">
            {defaults.map((r) => (
              <AccordionItem key={r.role} value={r.role}>
                <AccordionTrigger className="py-3 text-sm font-medium hover:no-underline">
                  <span className="flex items-center gap-2">
                    {r.label}
                    <Badge variant="secondary" className="text-xs">{r.permissions.includes("*") ? "All access" : `${r.permissions.length} permissions`}</Badge>
                  </span>
                </AccordionTrigger>
                <AccordionContent className="pb-4">
                  {r.permissions.includes("*") ? (
                    <p className="text-sm text-muted-foreground">
                      Organization Owners have unrestricted access to every module, including billing and role management.
                    </p>
                  ) : (
                    <div className="flex flex-wrap gap-1.5">
                      {r.permissions.map((p) => (
                        <Badge key={p} variant="outline" className="text-xs" title={PERMISSION_CATALOG[p] ?? p}>
                          {PERMISSION_CATALOG[p] ?? p}
                        </Badge>
                      ))}
                    </div>
                  )}
                </AccordionContent>
              </AccordionItem>
            ))}
          </Accordion>
        </CardContent>
      </Card>
    </section>
  );
}

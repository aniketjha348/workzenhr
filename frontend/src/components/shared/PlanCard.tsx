"use client";

// ERP PlanCard (ported from @erp/common ui/PlanCard): subscription plan card
// with monthly/yearly pricing, module and permission lists and edit/delete
// actions, rebuilt on WorkZen Card/Button/Badge.

import { motion, useReducedMotion } from "framer-motion";
import { Box, Edit, Shield, Trash2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";

export interface PlanModule {
  id: string;
  name: string;
  slug: string;
}

export interface PlanPermission {
  id: string;
  key: string;
  action: string;
}

export interface Plan {
  id: string;
  name: string;
  slug: string;
  price_monthly: number | string;
  price_yearly: number | string;
  description: string;
  is_active: boolean;
  modules?: PlanModule[];
  permissions?: PlanPermission[];
}

export interface PlanCardProps {
  plan: Plan;
  onEdit?: (plan: Plan) => void;
  onDelete?: (plan: Plan) => void;
}

export function PlanCard({ plan, onEdit, onDelete }: PlanCardProps) {
  const reduced = useReducedMotion();
  const monthly = Number(plan.price_monthly);
  const yearly = Number(plan.price_yearly);
  const savings = monthly * 12 - yearly;

  return (
    <motion.div
      layout
      initial={reduced ? false : { opacity: 0, y: 20 }}
      animate={{ opacity: 1, y: 0 }}
      whileHover={reduced ? undefined : { y: -5 }}
      transition={{ duration: 0.3 }}
    >
      <Card className="flex h-full flex-col gap-0 overflow-hidden rounded-lg border-2 border-transparent p-0 transition-[border-color,box-shadow,transform] duration-300 hover:border-primary/25 hover:shadow-pop">
        <div className="flex flex-grow flex-col p-5">
          <div className="mb-4 flex items-start justify-between">
            <div>
              <h3 className="text-xl font-semibold text-foreground">{plan.name}</h3>
              <p className="font-mono text-sm text-muted-foreground">{plan.slug}</p>
            </div>
            <Badge variant={plan.is_active ? "success" : "neutral"}>{plan.is_active ? "Active" : "Inactive"}</Badge>
          </div>

          <div className="mb-6">
            <div className="flex items-baseline gap-1">
              <span className="text-3xl font-semibold text-primary-strong">${plan.price_monthly}</span>
              <span className="text-sm text-muted-foreground">/month</span>
            </div>
            <div className="text-sm text-muted-foreground">
              ${plan.price_yearly} / year{savings > 0 ? ` (save $${savings.toFixed(2)})` : ""}
            </div>
          </div>

          <p className="mb-6 line-clamp-3 text-sm text-muted-foreground">
            {plan.description || "No description provided."}
          </p>

          <div className="flex-grow space-y-4">
            {plan.modules && plan.modules.length > 0 && (
              <div className="space-y-2">
                <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                  <Box className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>Included modules</span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {plan.modules.map((m) => (
                    <Badge key={m.id} variant="secondary">
                      {m.name}
                    </Badge>
                  ))}
                </div>
              </div>
            )}
            {plan.permissions && plan.permissions.length > 0 && (
              <div className="space-y-2">
                <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                  <Shield className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>Permissions</span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {plan.permissions.map((p) => (
                    <Badge key={p.id} variant="outline" className="font-mono text-2xs">
                      {p.key}
                    </Badge>
                  ))}
                </div>
              </div>
            )}
          </div>
        </div>

        {(onEdit || onDelete) && (
          <div className="flex items-center justify-end gap-2 border-t border-border px-5 py-4">
            {onEdit && (
              <Button variant="outline" size="sm" onClick={() => onEdit(plan)}>
                <Edit className="h-3.5 w-3.5" aria-hidden="true" /> Edit
              </Button>
            )}
            {onDelete && (
              <Button variant="destructive" size="sm" onClick={() => onDelete(plan)}>
                <Trash2 className="h-3.5 w-3.5" aria-hidden="true" /> Delete
              </Button>
            )}
          </div>
        )}
      </Card>
    </motion.div>
  );
}

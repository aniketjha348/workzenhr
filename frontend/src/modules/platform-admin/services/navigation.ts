import {
  Activity,
  Building2,
  CreditCard,
  Layers,
  LayoutDashboard,
  Receipt,
  ScrollText,
  Settings,
  Users,
  type LucideIcon,
} from "lucide-react";

export interface PlatformNavItem {
  label: string;
  to: string;
  icon: LucideIcon;
  minRole: string;
}

export interface PlatformNavGroup {
  group: string;
  items: PlatformNavItem[];
}

export const PLATFORM_NAV: PlatformNavGroup[] = [
  {
    group: "Overview",
    items: [
      { label: "Dashboard", to: "/admin/dashboard", icon: LayoutDashboard, minRole: "SUPPORT" },
      { label: "Monitoring", to: "/admin/monitoring", icon: Activity, minRole: "SUPPORT" },
    ],
  },
  {
    group: "Tenants",
    items: [
      { label: "Organizations", to: "/admin/tenants", icon: Building2, minRole: "SUPPORT" },
      { label: "Subscriptions", to: "/admin/subscriptions", icon: CreditCard, minRole: "SUPPORT" },
      { label: "Billing & Invoices", to: "/admin/billing", icon: Receipt, minRole: "SUPPORT" },
      { label: "Plans", to: "/admin/plans", icon: Layers, minRole: "SUPPORT" },
    ],
  },
  {
    group: "Platform",
    items: [
      { label: "Users", to: "/admin/users", icon: Users, minRole: "SUPER_ADMIN" },
      { label: "Audit Logs", to: "/admin/audit-logs", icon: ScrollText, minRole: "SUPPORT" },
      { label: "Settings", to: "/admin/settings", icon: Settings, minRole: "SUPPORT" },
    ],
  },
];

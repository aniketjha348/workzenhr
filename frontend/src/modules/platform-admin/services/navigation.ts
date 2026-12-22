import {
  Activity,
  Boxes,
  Building2,
  Calendar,
  CreditCard,
  Layers,
  LayoutDashboard,
  Receipt,
  ScrollText,
  Settings,
  Shield,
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
    group: "Catalog & Access",
    items: [
      { label: "Access Bundles", to: "/admin/access-bundles", icon: Boxes, minRole: "SUPPORT" },
      { label: "Role Templates", to: "/admin/role-templates", icon: Shield, minRole: "SUPPORT" },
      { label: "Global Holidays", to: "/admin/global-holidays", icon: Calendar, minRole: "SUPPORT" },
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

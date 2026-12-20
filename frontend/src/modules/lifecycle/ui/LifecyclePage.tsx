"use client";

// WorkZen HR — Onboarding & Exit (employee lifecycle) page: offers,
// preboarding, onboarding task board, probation tracker, exit register
// (with exit-flow configs) and checklist templates.

import { startTransition } from "react";
import { UserRoundPlus } from "lucide-react";
import { PageHeader } from "@/components/shared/PageHeader";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { ExitsTab } from "./ExitsTab";
import { OffersTab } from "./OffersTab";
import { OnboardingTab } from "./OnboardingTab";
import { PreboardingTab } from "./PreboardingTab";
import { ProbationTab } from "./ProbationTab";
import { TemplatesTab } from "./TemplatesTab";

type LifecycleTabKey = "offers" | "preboarding" | "onboarding" | "probation" | "exits" | "templates";

export default function LifecyclePage() {
  const [tabParam, setTabParam] = useUrlString("tab", "onboarding");
  const tab: LifecycleTabKey =
    tabParam === "offers" ||
    tabParam === "preboarding" ||
    tabParam === "probation" ||
    tabParam === "exits" ||
    tabParam === "templates"
      ? tabParam
      : "onboarding";

  return (
    <>
      <PageHeader icon={UserRoundPlus} animate
        title="Onboarding & Exit"
        description="Offers, preboarding, onboarding checklists, probation tracking, exits and full & final settlements."
      />
      <Tabs value={tab} onValueChange={(v) => startTransition(() => setTabParam(v))}>
        <TabsList aria-label="Lifecycle views" className="h-auto flex-wrap">
          <TabsTrigger value="offers">Offers</TabsTrigger>
          <TabsTrigger value="preboarding">Preboarding</TabsTrigger>
          <TabsTrigger value="onboarding">Onboarding</TabsTrigger>
          <TabsTrigger value="probation">Probation</TabsTrigger>
          <TabsTrigger value="exits">Exits</TabsTrigger>
          <TabsTrigger value="templates">Templates</TabsTrigger>
        </TabsList>
        <TabsContent value="offers" className="mt-4">
          <OffersTab />
        </TabsContent>
        <TabsContent value="preboarding" className="mt-4">
          <PreboardingTab />
        </TabsContent>
        <TabsContent value="onboarding" className="mt-4">
          <OnboardingTab />
        </TabsContent>
        <TabsContent value="probation" className="mt-4">
          <ProbationTab />
        </TabsContent>
        <TabsContent value="exits" className="mt-4">
          <ExitsTab />
        </TabsContent>
        <TabsContent value="templates" className="mt-4">
          <TemplatesTab />
        </TabsContent>
      </Tabs>
    </>
  );
}

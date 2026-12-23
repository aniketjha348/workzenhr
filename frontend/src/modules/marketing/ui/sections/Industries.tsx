"use client";

// Industry solutions — a tabbed strip with tailored bullet lines per industry.
import { Briefcase, Check, Cpu, Factory, ShoppingBag, type LucideIcon } from "lucide-react";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Reveal, SectionHeading } from "../Reveal";
import { Integrations } from "./Integrations";

const INDUSTRIES: {
  key: string;
  label: string;
  icon: LucideIcon;
  headline: string;
  description: string;
  bullets: string[];
}[] = [
  {
    key: "technology",
    label: "Technology",
    icon: Cpu,
    headline: "For teams that ship weekly",
    description:
      "Engineering orgs blend full-timers, interns and contractors — and change shape constantly.",
    bullets: [
      "Track contractors and interns alongside permanent headcount",
      "Automate probation and confirmation cycles with scheduled reviews",
    ],
  },
  {
    key: "manufacturing",
    label: "Manufacturing",
    icon: Factory,
    headline: "For plants that never pause",
    description: "Shift-based work needs attendance that survives the shop floor.",
    bullets: [
      "Shift rosters, overtime and biometric punch-in reconciliation",
      "Statutory wage and OT components configured per plant and state",
    ],
  },
  {
    key: "retail",
    label: "Retail & E-commerce",
    icon: ShoppingBag,
    headline: "For seasons that spike",
    description:
      "Hiring surges across stores and warehouses, then settles — your HR platform should keep up either way.",
    bullets: [
      "Bulk-hire pipelines that move hundreds of applicants at once",
      "Store-level attendance with area-manager approval routing",
    ],
  },
  {
    key: "services",
    label: "Professional Services",
    icon: Briefcase,
    headline: "For client-facing teams",
    description: "Consultancies where leave, utilization and staffing decisions meet.",
    bullets: [
      "Project-tagged leave and utilization reporting",
      "Designation frameworks that map to every consultant level",
    ],
  },
];

export function Industries() {
  return (
    <section id="solutions" aria-labelledby="industries-heading" className="py-20 sm:py-24">
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <SectionHeading
          id="industries-heading"
          eyebrow="Industries"
          title="Shaped for your kind of work"
          description="One calm platform, configured for the rhythm of your industry."
        />

        <Reveal className="mt-10">
          <Tabs defaultValue="technology" className="w-full">
            <TabsList aria-labelledby="industries-heading" className="mx-auto w-fit max-w-full flex-wrap justify-center gap-1 overflow-visible rounded-lg border-0 border-b-0 bg-muted p-1 max-sm:pr-1 max-sm:[mask-image:none]">
              {INDUSTRIES.map((industry) => (
                <TabsTrigger
                  key={industry.key}
                  value={industry.key}
                  className="h-8 flex-none rounded-full border-0 border-b-0 px-4 py-2 text-sm data-[state=active]:bg-card data-[state=active]:text-foreground data-[state=active]:shadow-xs"
                >
                  {industry.label}
                </TabsTrigger>
              ))}
            </TabsList>
            {INDUSTRIES.map((industry) => (
              <TabsContent key={industry.key} value={industry.key} className="mt-8">
                <div className="mx-auto max-w-2xl rounded-xl border bg-card p-6 shadow-sm sm:p-8">
                  <div className="flex items-center gap-3">
                    <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-black/[0.04] dark:ring-white/[0.06]">
                      <industry.icon className="h-5 w-5" />
                    </span>
                    <h3 className="text-lg font-semibold tracking-tight">{industry.headline}</h3>
                  </div>
                  <p className="mt-3 text-sm leading-relaxed text-muted-foreground">
                    {industry.description}
                  </p>
                  <ul className="mt-5 space-y-2.5">
                    {industry.bullets.map((bullet) => (
                      <li key={bullet} className="flex items-start gap-2.5 text-sm">
                        <Check
                          className="mt-0.5 h-4 w-4 shrink-0 text-primary-strong"
                          strokeWidth={2.5}
                        />
                        {bullet}
                      </li>
                    ))}
                  </ul>
                </div>
              </TabsContent>
            ))}
          </Tabs>
        </Reveal>
        <Integrations />
      </div>
    </section>
  );
}

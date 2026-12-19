// Search-intent landing pages for issue #132. Each page targets a distinct
// buyer intent and links back to the two broad pillar pages
// (/hrms-software and /payroll-software-india) instead of repeating them.
// Only product capabilities that exist in the repository are described.

export type ContentSection = {
  id: string;
  heading: string;
  intro?: string;
  paragraphs?: string[];
  items?: { title: string; desc: string }[];
  steps?: { title: string; desc: string }[];
};

export type ContentFaq = { q: string; a: string };

export type RelatedLink = { label: string; href: string; desc: string };

export type LandingPageContent = {
  slug: string;
  metaTitle: string;
  metaDescription: string;
  ogTitle: string;
  ogDescription: string;
  h1: string;
  intro: string;
  introParagraphs: string[];
  sections: ContentSection[];
  faqs: ContentFaq[];
  related: RelatedLink[];
  ctaTitle: string;
  ctaText: string;
};

export const LANDING_PAGES: LandingPageContent[] = [
  {
    slug: "free-hrms-software-india",
    metaTitle: "Free HRMS Software in India — Free Forever for 10 Employees",
    metaDescription:
      "Use WorkZen HR free forever for up to 10 employees: employee records, attendance, leave, announcements and employee self-service. No credit card. Upgrade for Indian payroll and recruitment.",
    ogTitle: "Free HRMS Software in India | WorkZen HR",
    ogDescription:
      "A free-forever HRMS plan for up to 10 employees, with paid upgrades for Indian payroll, recruitment and performance. See exactly what the free plan includes and where the limits are.",
    h1: "Free HRMS software in India — what is actually free",
    intro:
      "WorkZen HR's Starter plan is free forever for organisations with up to 10 employees. It covers the core HR records, attendance, leave and employee self-service workflow, without a credit card or a time-limited trial.",
    introParagraphs: [
      "Many \"free\" HR tools are trial plans that expire or export-limited demos. The Starter plan is a real workspace on your own subdomain (for example acme.workzenhr.in) with the same tenant isolation and permission checks as the paid plans.",
      "This page explains what the free plan includes, what needs a paid plan, and when a small Indian team should upgrade. It does not claim awards, ratings or customer counts — those are not published.",
    ],
    sections: [
      {
        id: "included",
        heading: "What the free Starter plan includes",
        intro:
          "The free plan is built for a single HR owner or a small office that needs one place for employee records and daily attendance.",
        items: [
          {
            title: "Employee records and directory",
            desc: "Employee profiles, departments, designations, teams, locations, org chart and CSV import/export. Custom fields let you keep the few extra columns your spreadsheets used.",
          },
          {
            title: "Attendance and shifts",
            desc: "Web punch in/out, shift templates and assignments, holidays, weekly offs, a team attendance view and punch-correction requests.",
          },
          {
            title: "Leave management",
            desc: "Leave types, policies, accruals, balances, a team leave calendar, blackout dates and an apply/approve flow with balance checks.",
          },
          {
            title: "Employee self-service",
            desc: "Employees sign in to see their own records, punch attendance, apply for leave and track requests. The self-service view is designed for phones and supports English and Hindi.",
          },
          {
            title: "Announcements and approvals",
            desc: "Company announcements and an approval inbox for leave and attendance-correction requests so approvals do not get lost in chat.",
          },
          {
            title: "Isolated workspace",
            desc: "Separate tenant schema with PostgreSQL row-level security, role-based permissions and an append-only audit log. CSV export stays available at any time.",
          },
        ],
      },
      {
        id: "paid",
        heading: "What needs a paid plan",
        intro:
          "Payroll, recruitment, performance, documents, expenses, advanced assets and custom domains are paid modules. The pricing page is the authoritative list of plan entitlements.",
        paragraphs: [
          "Indian payroll is heavy on statutory logic — PF, ESI, professional tax and TDS — so it is not included in the free tier. If you only need to track people, attendance and leave, the free plan is enough for 10 employees.",
          "Professional, Business and Enterprise plans are billed per employee per month in INR, exclusive of taxes. Prices and seat bands are shown on the pricing page and are read from the live plan catalog.",
        ],
      },
      {
        id: "upgrade",
        heading: "When a 10-person team should upgrade",
        steps: [
          {
            title: "You cross 10 active employees",
            desc: "The free plan caps active employees at 10. Paid plans raise the cap and add modules; choose a plan by the number of employees and the modules you actually use.",
          },
          {
            title: "You want to run payroll in the same system",
            desc: "Upgrade when you are ready to stop copying attendance and leave data into a separate payroll spreadsheet. Approved leave and LOP from attendance flow into the pay run.",
          },
          {
            title: "You need hiring and performance",
            desc: "Recruitment adds job openings, candidates, interviews and public careers pages. Performance adds review cycles, goals, feedback and ratings.",
          },
          {
            title: "You need more controls",
            desc: "Paid plans add documents with access logs, expense claims, asset custody, custom roles, audit exports and — on eligible plans — custom domains with automatic TLS.",
          },
        ],
      },
      {
        id: "start",
        heading: "How to start without a sales call",
        paragraphs: [
          "Sign up, choose a workspace slug, and your isolated workspace is created on its own subdomain. Add employees through the CSV import wizard or one by one, invite your team, and start with attendance and leave.",
          "If you want a walkthrough first, book a demo with your own workflow. There is no requirement to take a call to use the free plan.",
        ],
      },
    ],
    faqs: [
      {
        q: "Is the free plan really free, or a trial?",
        a: "The Starter plan is free forever for up to 10 employees. It is not a time-limited trial. Paid modules and higher employee caps need a paid plan.",
      },
      {
        q: "Does the free plan include Indian payroll?",
        a: "No. Payroll with PF, ESI, professional tax and TDS is a paid module. The free plan covers employee records, attendance, leave, announcements, approvals and employee self-service.",
      },
      {
        q: "Can I export my data from the free plan?",
        a: "Yes. Administrators can export employees, attendance, leave and payroll data to CSV at any time, and stored documents are individually downloadable.",
      },
      {
        q: "Do you need a credit card to sign up?",
        a: "No. You can create the workspace without a credit card and upgrade only when you need paid modules or more employees.",
      },
    ],
    related: [
      { label: "Compare all plans and prices", href: "/pricing", desc: "Live per-employee pricing in INR and the feature list for Starter, Professional, Business and Enterprise." },
      { label: "HRMS for small businesses in India", href: "/hrms-for-small-business-india", desc: "How to choose between the free tier and paid plans for a 10–100 person company." },
      { label: "HRMS software in India", href: "/hrms-software", desc: "The complete HRMS scope: HR records, attendance, leave, payroll, recruitment and performance." },
    ],
    ctaTitle: "Create a free workspace for up to 10 employees",
    ctaText: "No credit card. Pick a subdomain, import your employee list and start with attendance and leave today.",
  },
  {
    slug: "biometric-attendance-software",
    metaTitle: "Biometric Attendance Software for Indian Offices — WorkZen HR",
    metaDescription:
      "Connect ZKTeco/eSSL, Matrix and Hikvision biometric devices to payroll-ready attendance. Shift rules, corrections with approvals, raw event audit and failed-event visibility. Web punch included.",
    ogTitle: "Biometric Attendance Software | WorkZen HR",
    ogDescription:
      "Biometric device ingestion for ZKTeco/eSSL, Matrix and Hikvision, with employee mapping, raw event audit, shifts and attendance corrections that feed payroll LOP.",
    h1: "Biometric attendance software that feeds payroll, not another spreadsheet",
    intro:
      "WorkZen HR ingests punch events from ZKTeco/eSSL, Matrix and Hikvision devices, maps them to employee records and applies your shifts, holidays and correction rules — so approved attendance flows straight into payroll loss-of-pay.",
    introParagraphs: [
      "A biometric reader on the door only solves identity. The harder problem is turning thousands of raw punches into a monthly attendance record that HR and payroll can trust. WorkZen keeps the raw event stream and the derived attendance side by side.",
    ],
    sections: [
      {
        id: "devices",
        heading: "Device connectors and ingestion",
        intro:
          "Device ingestion is built for the hardware Indian offices commonly install, without requiring a separate middleware licence.",
        items: [
          {
            title: "ZKTeco and eSSL",
            desc: "Connector support for common ZKTeco/eSSL attendance terminals, with employee mapping from device user id to the WorkZen employee record.",
          },
          {
            title: "Matrix",
            desc: "Ingest punch events from Matrix biometric terminals using the same mapping and audit flow.",
          },
          {
            title: "Hikvision",
            desc: "Connect Hikvision devices and map device identities to employees before events count toward attendance.",
          },
          {
            title: "Raw event audit and failures",
            desc: "Every ingested event is stored with its source and processing result. Unmapped or failed events stay visible instead of disappearing silently, so you can fix mappings and reprocess.",
          },
        ],
      },
      {
        id: "rules",
        heading: "From punches to a payroll-ready attendance record",
        steps: [
          {
            title: "Map employees once",
            desc: "Link each device user id to an employee. Unmapped events are flagged so a new joiner or re-enrolled finger does not silently drop days.",
          },
          {
            title: "Apply shifts and calendars",
            desc: "Shift templates and assignments, weekly offs and holiday calendars determine which punches count and how late or early they are.",
          },
          {
            title: "Let employees correct mistakes",
            desc: "Forgotten punches happen. Employees raise a correction request; approvers review it directly or through a multi-level approval chain. Approved corrections update the attendance record and the change is audited.",
          },
          {
            title: "Send approved LOP to payroll",
            desc: "Payroll reads the approved attendance and leave outcomes for the pay period and applies loss of pay to the salary computation — no re-keying from a biometric export.",
          },
        ],
      },
      {
        id: "controls",
        heading: "Controls that matter for audits and disputes",
        paragraphs: [
          "Attendance disputes usually start with \"the machine missed my punch\". Because raw device events, correction requests, approvals and the final attendance record are all stored together in the tenant workspace, HR can reconstruct what happened on a date.",
          "Access is permission-checked on every request and tenant-scoped at the database layer. Attendance can be exported to CSV at any time if your finance team needs a working copy.",
        ],
      },
      {
        id: "whofor",
        heading: "Who this fits",
        paragraphs: [
          "It fits offices and factories that already have biometric devices and want attendance to connect to leave, corrections and payroll in one system. If you punch from phones or browsers, web punch in/out is included in the same attendance module.",
          "For teams that also need payroll with PF, ESI, professional tax and TDS, this sits inside the same workspace as /payroll-software-india.",
        ],
      },
    ],
    faqs: [
      {
        q: "Which biometric brands can I connect?",
        a: "WorkZen HR includes ingestion connectors for ZKTeco/eSSL, Matrix and Hikvision devices. Device models should be confirmed during onboarding or a demo.",
      },
      {
        q: "Can employees fix a missed punch?",
        a: "Yes. Employees raise punch-correction requests, approvers review them directly or via multi-level approval chains, and approved corrections update the attendance record.",
      },
      {
        q: "Does biometric attendance feed payroll?",
        a: "Yes. Approved attendance and leave outcomes for the pay period feed payroll loss-of-pay (LOP) so the salary run uses the same attendance record.",
      },
      {
        q: "Do I need biometric hardware to use attendance?",
        a: "No. Web punch in/out, shifts, holidays, corrections and work-from-home requests work without any device. Biometric ingestion is an additional connector.",
      },
    ],
    related: [
      { label: "Payroll software in India", href: "/payroll-software-india", desc: "How approved attendance and LOP flow into Indian statutory payroll." },
      { label: "Leave management software", href: "/leave-management-software", desc: "Connect leave balances, approvals and team calendars to the same attendance record." },
      { label: "Product evidence", href: "/evidence", desc: "The factual scope of time, attendance and biometric features in the current release." },
    ],
    ctaTitle: "See biometric attendance with your own shift pattern",
    ctaText: "Book a walkthrough and we will map your device, shifts and correction policy to WorkZen HR.",
  },
  {
    slug: "employee-self-service-software",
    metaTitle: "Employee Self-Service Software in India — Mobile-First ESS | WorkZen HR",
    metaDescription:
      "Employee self-service for Indian teams: phone-friendly attendance punch, leave and WFH requests, payslips, tax declarations, approval inbox and English/Hindi self-service.",
    ogTitle: "Employee Self-Service Software | WorkZen HR",
    ogDescription:
      "A mobile-first employee self-service workspace: attendance, leave, work from home, payslips, tax declarations and approvals in English and Hindi.",
    h1: "Employee self-service software employees can actually use on a phone",
    intro:
      "WorkZen HR gives every employee a self-service workspace that works on a phone first. Employees punch attendance, apply for leave or work from home, download payslips, submit tax declarations and track approvals without emailing HR.",
    introParagraphs: [
      "The self-service area is available in English and Hindi (Devanagari), with en-IN date and number formatting. It runs inside the same tenant workspace and permission model as the HR console, so new hires get access to the right module without a separate portal.",
    ],
    sections: [
      {
        id: "tasks",
        heading: "What employees can do themselves",
        items: [
          {
            title: "Punch attendance and see their record",
            desc: "Web check-in and check-out, a personal attendance view, shift and holiday information, and punch-correction requests when a punch is missing.",
          },
          {
            title: "Apply for leave and work from home",
            desc: "See balances, apply against leave types, check the team calendar and raise work-from-home requests that the server validates against policy limits, holidays and leave conflicts.",
          },
          {
            title: "Download payslips and tax documents",
            desc: "Employees with payroll access view their payslips, salary breakup and year-to-date figures, and download tax certificates where Form 16 support applies.",
          },
          {
            title: "Submit tax declarations and proofs",
            desc: "Enter investment declarations and upload proofs for TDS projection, so finance does not collect paper forms every quarter.",
          },
          {
            title: "Raise expenses and track reimbursements",
            desc: "Submit expense claims with receipts against policy limits and follow their status through approval and payroll hand-off where the expenses module is enabled.",
          },
          {
            title: "One approval inbox",
            desc: "Managers and employees see pending requests in one inbox and act on them without hunting through mail or chat threads.",
          },
        ],
      },
      {
        id: "managers",
        heading: "What managers and HR gain",
        paragraphs: [
          "Every employee-initiated action creates a structured, permission-checked record instead of a message in a personal chat. Attendance corrections, leave and WFH requests follow the tenant's approval flow, and the resulting status is visible to both employee and HR.",
          "Because self-service writes into the same employee record used by payroll and reports, HR stops reconciling spreadsheets and emails at month end. Password reset, session management and optional multi-factor authentication are part of the same sign-in.",
        ],
      },
      {
        id: "rollout",
        heading: "Rolling ESS out to a small team",
        steps: [
          { title: "Import employees", desc: "Add employee records and reporting managers through the CSV import wizard or manually." },
          { title: "Configure leave and attendance", desc: "Set leave types, balances, shifts, holidays and the approval chain you want for requests." },
          { title: "Invite employees", desc: "Employees sign in to the workspace subdomain, see their own record and start applying for leave or correcting punches." },
          { title: "Review in one inbox", desc: "Managers approve or reject requests; HR can audit every action from the employee record." },
        ],
      },
    ],
    faqs: [
      {
        q: "Does employee self-service work on mobile phones?",
        a: "Yes. The employee workspace is designed phone-first with a mobile bottom navigation for attendance, leave, work from home, payslips, tax declarations and the approval inbox.",
      },
      {
        q: "Which languages are supported?",
        a: "Employee self-service is available in English and Hindi (Devanagari). Date and number formatting use the en-IN locale.",
      },
      {
        q: "Can employees see other employees' salary or leave records?",
        a: "No. Permissions and tenant isolation are enforced server-side on every request. Employees only see records their role allows.",
      },
      {
        q: "Is employee self-service part of the free plan?",
        a: "Yes. Employee self-service for up to 10 employees is included in the free Starter plan. Paid modules such as payroll and expenses follow the plan entitlements.",
      },
    ],
    related: [
      { label: "Leave management software", href: "/leave-management-software", desc: "Balances, policies, calendars and approvals behind the ESS leave screen." },
      { label: "Biometric attendance software", href: "/biometric-attendance-software", desc: "Connect device punches to the same employee attendance record." },
      { label: "HRMS software in India", href: "/hrms-software", desc: "The full HRMS module scope in one workspace." },
    ],
    ctaTitle: "Give your team a phone-first self-service workspace",
    ctaText: "Start free for up to 10 employees, or book a demo to see the employee and manager views together.",
  },
  {
    slug: "payroll-software-for-small-business-india",
    metaTitle: "Payroll Software for Small Businesses in India — WorkZen HR",
    metaDescription:
      "Run monthly payroll for a small Indian company: salary structures, pay runs with maker-checker approval, PF/ESI/PT/TDS rule packs, payslips, bank advice and statutory exports.",
    ogTitle: "Payroll Software for Small Businesses in India | WorkZen HR",
    ogDescription:
      "Small-business payroll in India without spreadsheet rework: salary templates, maker-checker pay runs, payslips, PF/ESI/PT/TDS and filing-ready exports.",
    h1: "Payroll software for small businesses in India without spreadsheet rework",
    intro:
      "If one person runs HR and finance in a 10–100 employee company, payroll is where month-end time disappears. WorkZen HR puts salary structures, attendance and leave, statutory deductions and pay-run approvals in one workspace.",
    introParagraphs: [
      "This page is for small companies that have outgrown a single payroll sheet. It focuses on the monthly operating workflow rather than repeating the full Indian statutory reference on /payroll-software-india.",
    ],
    sections: [
      {
        id: "month",
        heading: "A small-business pay run, step by step",
        steps: [
          { title: "Keep salary structures structured", desc: "Salary templates define components as fixed amounts, percentages of Basic/Gross/CTC, balance-of-CTC or formula lines. Each employee has an effective-dated structure revision, so mid-year increments are traceable." },
          { title: "Create the monthly run", desc: "Choose the period and pay group and run a regular pay cycle. Attendance LOP, leave outcomes, arrears from revisions and active loan EMIs are pulled in automatically." },
          { title: "Review before anyone is paid", desc: "Check gross, deductions, net pay and the validation panel. Blocker errors such as negative net pay or missing bank/PAN details must be resolved before approval." },
          { title: "Use maker-checker approval", desc: "The person who prepares or processes the run cannot approve it. A different authorised approver signs off, which is a simple internal control for a small finance team." },
          { title: "Record payment and lock", desc: "Record per-employee payment status, mark the run paid to generate the accounting journal, and lock the run so it cannot be reversed accidentally." },
          { title: "Export for bank, PF and tax", desc: "Download bank advice (NEFT), PF ECR, ESI and professional-tax files, and keep TDS challans and returns linked to the same run." },
        ],
      },
      {
        id: "statutory",
        heading: "Indian statutory deductions without hard-coded rates",
        paragraphs: [
          "PF, ESI, professional tax and TDS are modelled as configurable, versioned rule packs. When a rate, ceiling or slab changes, the rule pack is revised and the payslip records which rule version produced it. That trail is useful when an employee or an advisor asks how a number was calculated.",
          "WorkZen computes the deductions and produces export files, but your company and its advisor remain responsible for reviewing final filings. WorkZen does not promise compliance outcomes.",
        ],
      },
      {
        id: "payroll-pain",
        heading: "What it removes from the month-end routine",
        items: [
          { title: "No attendance copy-paste", desc: "Attendance and approved leave from the same workspace determine LOP for the run." },
          { title: "No per-employee salary sheet", desc: "Payslips are generated from the run and are available to employees in self-service." },
          { title: "No separate loan register", desc: "Loans and advances have reducing-balance schedules; due installments are recovered inside the run." },
          { title: "No last-minute formula edits", desc: "Validation errors are surfaced before approval, and the report lists which employees block the run." },
        ],
      },
      {
        id: "pricing",
        heading: "Cost for a small team",
        paragraphs: [
          "The Starter plan is free for up to 10 employees and covers HR records, attendance, leave and self-service. Payroll and the other paid modules start on the Professional plan at ₹149 per employee per month (INR, exclusive of taxes); current seat prices and annual options are on the pricing page.",
          "For a 25-person company, that is a predictable per-employee line item rather than a separate payroll software licence plus an HR tool. See /pricing for live plan prices and what each plan includes.",
        ],
      },
    ],
    faqs: [
      {
        q: "Can I run payroll for 15–50 employees in WorkZen HR?",
        a: "Yes. Paid plans raise the employee cap and include payroll, salary structures, pay runs, payslips, loans, statutory exports and reports. Check the pricing page for the seat limits of each plan.",
      },
      {
        q: "Does WorkZen file PF, ESI or TDS returns automatically?",
        a: "WorkZen generates filing-ready export files (PF ECR, ESI, professional-tax files, bank advice, TDS challans, 24Q and Form 16 support) from the paid run. Your company or advisor reviews and files them with the authorities.",
      },
      {
        q: "Is maker-checker approval required for payroll?",
        a: "Yes. The user who prepared or processed a run cannot approve it. A different authorised approver must approve the run before payment.",
      },
      {
        q: "Can employees download their own payslips?",
        a: "Yes. Employees with self-service access can view payslips, salary breakups and year-to-date figures for their own record.",
      },
    ],
    related: [
      { label: "Payroll software in India", href: "/payroll-software-india", desc: "The full statutory and export scope behind the pay run." },
      { label: "HRMS for small businesses in India", href: "/hrms-for-small-business-india", desc: "Putting HR records, attendance, leave and payroll in one workspace." },
      { label: "Pricing", href: "/pricing", desc: "Live per-employee plan prices in INR." },
    ],
    ctaTitle: "Run this month's payroll in one workspace",
    ctaText: "Book a demo with your salary structure, or start free with HR, attendance and leave for up to 10 employees.",
  },
  {
    slug: "leave-management-software",
    metaTitle: "Leave Management Software in India — Policies, Balances & Approvals",
    metaDescription:
      "Track leave types, accruals, carry-forward, balances, team calendar, blackout dates and multi-level approvals. Leave balances and approved leave connect to attendance and payroll.",
    ogTitle: "Leave Management Software | WorkZen HR",
    ogDescription:
      "Leave policies, accrual and carry-forward, balance tracking, team calendar, blackout rules and approval chains in one workspace — connected to payroll.",
    h1: "Leave management software that keeps balances and approvals honest",
    intro:
      "WorkZen HR manages leave from policy definition to balance deduction and approval. Employees see accurate balances, managers see who is away, and payroll sees the approved outcome for the period.",
    introParagraphs: [
      "Leave usually breaks when balances live in one spreadsheet, approvals live in email and payroll uses a third copy. One shared ledger inside the HR workspace removes the reconciliation.",
    ],
    sections: [
      {
        id: "policy",
        heading: "Policies, accruals and balances",
        items: [
          { title: "Leave types and policies", desc: "Define paid or unpaid leave types, annual allowances, eligibility rules, negative-balance handling and policy settings per tenant." },
          { title: "Accrual and carry-forward", desc: "Monthly or periodic accrual credits are posted by a scheduled worker, with expiry and carry-forward handled on the leave ledger so the balance can be reconstructed." },
          { title: "Ledger-backed balances", desc: "Every accrual, usage and adjustment is an entry in the leave ledger. Balances are not a single editable cell, which makes corrections auditable." },
          { title: "Team calendar and blackouts", desc: "A team calendar shows who is away. Blackout dates let HR block leave during critical periods with a reason." },
        ],
      },
      {
        id: "requests",
        heading: "Applying, approving and correcting",
        steps: [
          { title: "Employee applies with a balance check", desc: "The server validates dates, policy, balance, blackout dates and overlap before a request is accepted. Reversed dates and invalid ranges are rejected." },
          { title: "Approvers act in one inbox", desc: "Managers approve or reject directly or through a configurable multi-level approval chain. Concurrent decisions are claimed atomically so a request cannot be approved twice." },
          { title: "Balances move on the decision", desc: "Pending days are reserved on application and move to used on approval. Rejection or cancellation releases the pending balance with ledger entries." },
          { title: "Corrections stay traceable", desc: "Each decision records the reviewer and note. Approved leave and attendance outcomes feed payroll loss-of-pay for the pay period." },
        ],
      },
      {
        id: "safety",
        heading: "Concurrency and correctness details",
        paragraphs: [
          "Two approvers clicking at the same time, or an employee submitting an overlapping request on a slow connection, are common sources of leave errors. WorkZen serialises leave requests per employee and uses guarded status claims for decisions, so a duplicate action gets a clear conflict instead of double-deducting a balance.",
          "Approved leave also checks for conflicts with work-from-home requests where the tenant enables both, and holidays and working-day counts are calculated from the tenant calendar rather than a hard-coded Monday-to-Friday week.",
        ],
      },
      {
        id: "connected",
        heading: "Connected to the rest of HR",
        paragraphs: [
          "Leave is not a standalone app. It shares the employee record with attendance and payroll, appears in employee self-service in English and Hindi, and is available on the free Starter plan for up to 10 employees.",
          "If you are replacing spreadsheets across HR, see /hrms-software for the wider module set.",
        ],
      },
    ],
    faqs: [
      {
        q: "Does the server check leave balances and overlaps?",
        a: "Yes. The server validates dates, policy, balance, blackout dates and overlaps on application, and serialises overlapping requests per employee to prevent race conditions.",
      },
      {
        q: "Can we have multi-level leave approval?",
        a: "Yes. Leave requests can run through configurable multi-level approval chains, with decisions claimed atomically so two approvers cannot double-apply a decision.",
      },
      {
        q: "Does approved leave affect payroll?",
        a: "Yes. Approved leave and attendance outcomes for the pay period are read by payroll when computing loss of pay.",
      },
      {
        q: "Is leave management included in the free plan?",
        a: "Yes. Leave management, including types, balances, calendar and approvals, is included in the free Starter plan for up to 10 employees.",
      },
    ],
    related: [
      { label: "Employee self-service software", href: "/employee-self-service-software", desc: "How employees apply for leave and track balances from a phone." },
      { label: "Biometric attendance software", href: "/biometric-attendance-software", desc: "Attendance and corrections that sit beside the leave calendar." },
      { label: "HRMS software in India", href: "/hrms-software", desc: "The full HRMS scope in one workspace." },
    ],
    ctaTitle: "Move leave out of spreadsheets and email",
    ctaText: "Start free for up to 10 employees, or book a demo with your leave policy and approval chain.",
  },
  {
    slug: "hrms-for-small-business-india",
    metaTitle: "HRMS for Small Businesses and Startups in India — WorkZen HR",
    metaDescription:
      "An HRMS for 10–100 person Indian companies: employee records, attendance, leave, self-service, payroll with PF/ESI/PT/TDS, hiring and performance — starting free for 10 employees.",
    ogTitle: "HRMS for Small Businesses and Startups in India | WorkZen HR",
    ogDescription:
      "How a small Indian company can replace spreadsheets and point tools with one tenant-isolated HRMS, starting free for up to 10 employees.",
    h1: "HRMS for small businesses and startups in India",
    intro:
      "A growing Indian company usually starts with a spreadsheet for employees, a biometric device or a chat group for attendance, and a CA-maintained payroll sheet. WorkZen HR replaces that patchwork with one workspace that scales as you hire.",
    introParagraphs: [
      "This page is about choosing and rolling out an HRMS for a 10–100 employee company. For the complete module reference see /hrms-software; for Indian statutory payroll detail see /payroll-software-india.",
    ],
    sections: [
      {
        id: "signs",
        heading: "Signs your spreadsheets have stopped working",
        items: [
          { title: "Attendance takes a day to reconcile", desc: "Device exports, missed punches, leave messages and shift changes need manual matching every month before payroll can start." },
          { title: "Leave balances are disputed", desc: "Different copies of the leave sheet disagree, carry-forward is manual and nobody can explain a deduction." },
          { title: "Payroll is a black box", desc: "Only one person understands the salary sheet, and a single formula edit can break PF, ESI, PT or TDS without anyone noticing." },
          { title: "New hires wait for access", desc: "Onboarding, documents and asset handover happen over email with no checklist or audit trail." },
          { title: "Managers chase approvals", desc: "Leave and reimbursement approvals sit in personal inboxes instead of one visible queue." },
        ],
      },
      {
        id: "rollout",
        heading: "A practical 4-step rollout for a small team",
        steps: [
          { title: "Start with people and attendance", desc: "Create the workspace, import employees from CSV, set departments and reporting managers, and configure shifts and holidays. The free Starter plan covers up to 10 employees." },
          { title: "Turn on leave and self-service", desc: "Define leave types and balances, pick an approval flow, and invite employees. Attendance and leave requests start arriving in one inbox." },
          { title: "Add payroll when ready", desc: "Set salary templates, build each employee's structure and run a parallel month against your existing sheet before switching. Maker-checker approval needs a second authorised approver." },
          { title: "Layer on hiring and performance", desc: "Add recruitment for job openings and candidates, then performance cycles and goals once the core records are clean." },
        ],
      },
      {
        id: "why",
        heading: "Why one workspace matters for a small company",
        paragraphs: [
          "When attendance, leave and payroll share the same employee record, month-end reconciliation mostly disappears. Approval chains for leave, attendance corrections and expenses use the same inbox. Employee self-service in English and Hindi reduces questions to HR.",
          "Tenant isolation is enforced at the database layer with PostgreSQL row-level security, and each company works on its own subdomain with permissions re-checked on every request. Your data can be exported to CSV at any time — no lock-in.",
        ],
      },
      {
        id: "pricing",
        heading: "Pricing that starts at zero",
        paragraphs: [
          "The Starter plan is free forever for up to 10 employees and includes employee records, attendance, leave, announcements and self-service. Paid plans start at ₹149 per employee per month (INR, exclusive of taxes) and add payroll, recruitment, performance, documents and advanced controls; annual billing options are shown on /pricing.",
          "That makes the entry cost for a startup predictable: start on the free plan, then pay per employee only when you turn on payroll or cross 10 employees.",
        ],
      },
    ],
    faqs: [
      {
        q: "What is the right HRMS size for a startup with 20 employees?",
        a: "A 20-person company usually needs employee records, attendance, leave, self-service and — if it runs payroll in-house — Indian payroll. WorkZen's paid plans start at ₹149 per employee per month and include those modules according to the plan list on the pricing page.",
      },
      {
        q: "Can we migrate employee data from Excel?",
        a: "Yes. The CSV import wizard maps spreadsheet columns to employee fields, validates each row and shows a preview before committing. The team can help plan an HRMS migration.",
      },
      {
        q: "Is our data isolated from other companies?",
        a: "Yes. Each organisation is a separate tenant on its own subdomain, with PostgreSQL row-level security and permissions re-checked on every request.",
      },
      {
        q: "Do we need a dedicated HR person to run WorkZen?",
        a: "No. The workspace is designed for a founder or office manager who handles HR alongside other duties, with employee self-service reducing routine requests and an approval inbox for managers.",
      },
    ],
    related: [
      { label: "Free HRMS software in India", href: "/free-hrms-software-india", desc: "Exactly what the free Starter plan includes and when to upgrade." },
      { label: "Payroll software for small businesses in India", href: "/payroll-software-for-small-business-india", desc: "The monthly pay-run workflow for a small finance team." },
      { label: "Guides for choosing an HRMS", href: "/guides", desc: "Practical articles on HRMS vs spreadsheets, pricing and Indian payroll checklists." },
    ],
    ctaTitle: "Start with the free plan and add payroll when you are ready",
    ctaText: "Create a workspace for up to 10 employees at no cost, or book a demo to map your current HR process.",
  },
];

export function findLandingPage(slug: string): LandingPageContent | undefined {
  return LANDING_PAGES.find((page) => page.slug === slug);
}

export function requireLandingPage(slug: string): LandingPageContent {
  const page = findLandingPage(slug);
  if (!page) throw new Error(`Unknown landing page: ${slug}`);
  return page;
}

export function landingPagePath(slug: string): string {
  return `/${slug}`;
}

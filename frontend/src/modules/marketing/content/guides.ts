// Editorial guides for /guides (issue #132). Each article is server-rendered,
// original and scoped to a distinct reader question. Statutory articles avoid
// hard-coded rates and tell the reader to verify current notifications.

export type GuideBlock =
  | { type: "paragraph"; text: string }
  | { type: "list"; items: string[] }
  | { type: "subheading"; text: string };

export type GuideSection = {
  id: string;
  heading: string;
  blocks: GuideBlock[];
};

export type GuideArticle = {
  slug: string;
  title: string;
  metaTitle: string;
  metaDescription: string;
  ogDescription: string;
  excerpt: string;
  published: string;
  updated: string;
  readingMinutes: number;
  sections: GuideSection[];
  faqs: { q: string; a: string }[];
  related: { label: string; href: string }[];
  references?: { label: string; url: string }[];
};

export const GUIDES: GuideArticle[] = [
  {
    slug: "hrms-vs-spreadsheets-indian-companies",
    title: "HRMS vs spreadsheets for Indian companies",
    metaTitle: "HRMS vs Spreadsheets for Indian Companies — When to Switch",
    metaDescription:
      "A practical comparison of Excel HR sheets and an HRMS for Indian companies: where spreadsheets work, where they fail, and the true cost of keeping them.",
    ogDescription:
      "Where spreadsheets work for HR, where they fail as a team grows, and how to plan a low-risk switch to an HRMS.",
    excerpt:
      "Spreadsheets are cheap and flexible. They also hide formula errors, lose approval history and make payroll reconciliation manual. Here is how to decide when the switch pays off.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 6,
    sections: [
      {
        id: "why-spreadsheets-work",
        heading: "Why spreadsheets work at the start",
        blocks: [
          {
            type: "paragraph",
            text: "Every small Indian company starts HR in a spreadsheet. You already have Excel or Google Sheets, everyone knows how to open it, and changing a column takes seconds. For five employees, a sheet can hold names, phone numbers, joining dates and leave balances with almost no setup cost.",
          },
          {
            type: "paragraph",
            text: "The problem is not the first version. It is the fifteenth version, when three people have copies, someone edits a leave balance directly, and payroll starts from an attendance export that was filtered differently last month.",
          },
        ],
      },
      {
        id: "where-they-fail",
        heading: "Where HR spreadsheets start to fail",
        blocks: [
          {
            type: "list",
            items: [
              "Shared edits without history: a changed leave balance or salary formula leaves no record of who changed it or why.",
              "Manual attendance reconciliation: device exports, missed punches, leave and shift rules are matched by hand before every payroll.",
              "No access control: a single sheet is either shared with everyone or locked to one person who becomes a bottleneck.",
              "Broken approval trail: leave and reimbursement approvals happen in chat or email and never reach the sheet in a consistent way.",
              "Payroll formula risk: a copied formula can silently drop a PF ceiling, an ESI threshold or a TDS slab change.",
              "Security and privacy: employee personal data in a shared drive is hard to scope and harder to audit under India's DPDP Act, 2023.",
            ],
          },
        ],
      },
      {
        id: "comparison",
        heading: "Side-by-side comparison",
        blocks: [
          {
            type: "list",
            items: [
              "Cost: spreadsheets look free, but the HR person's reconciliation hours every month are a real cost. A per-employee HRMS makes that cost visible and predictable.",
              "Accuracy: a spreadsheet calculates only what someone typed. An HRMS validates dates, balances, overlaps and payroll blockers on the server before accepting an action.",
              "Approval history: a sheet records the final value. An HRMS records the request, the approver, the timestamp and the resulting balance or status.",
              "Employee access: in a sheet, employees either see everything or email HR. Self-service shows each employee only their own attendance, leave and payslips.",
              "Payroll connection: attendance and leave are copied into payroll by hand. In one workspace, approved LOP and leave flow into the pay run directly.",
              "Audit and export: both can export CSV, but an HRMS keeps a permission-checked audit trail alongside the export.",
            ],
          },
        ],
      },
      {
        id: "when-to-switch",
        heading: "When to switch",
        blocks: [
          {
            type: "paragraph",
            text: "Switch when one of these becomes true: you cross about 15–20 employees, you run payroll in-house, you have more than one manager approving leave, or you spend a full day reconciling attendance before payroll.",
          },
          {
            type: "paragraph",
            text: "You do not need a big-bang migration. A low-risk path is to move employee records and attendance first, run leave in parallel for one month, then switch payroll in a quiet month after comparing the output with your existing sheet.",
          },
        ],
      },
      {
        id: "what-to-look-for",
        heading: "What to check before choosing",
        blocks: [
          {
            type: "list",
            items: [
              "Can you export employees, attendance, leave and payroll to CSV at any time?",
              "Are roles and tenant data isolated server-side, not just hidden in the menu?",
              "Does the payroll module version statutory rule changes and show which rule produced a payslip?",
              "Does employee self-service work on a phone, including in Hindi if your staff needs it?",
              "Is there a free tier or trial so you can test the workflow before paying?",
            ],
          },
          {
            type: "paragraph",
            text: "WorkZen HR is built around this path: start free for up to 10 employees with records, attendance, leave and self-service, then add payroll and other modules when the spreadsheet cost becomes clear.",
          },
        ],
      },
    ],
    faqs: [
      {
        q: "Can a small company keep using Excel for HR?",
        a: "Yes, for a very small team with simple attendance and no in-house payroll. The case for an HRMS becomes stronger when approvals, payroll reconciliation and employee self-service start taking real time.",
      },
      {
        q: "Can I import my existing employee spreadsheet into WorkZen HR?",
        a: "Yes. The CSV import wizard maps spreadsheet columns to employee fields, validates each row and shows a preview before committing.",
      },
    ],
    related: [
      { label: "Free HRMS software in India", href: "/free-hrms-software-india" },
      { label: "HRMS for small businesses in India", href: "/hrms-for-small-business-india" },
      { label: "HRMS software in India", href: "/hrms-software" },
    ],
  },
  {
    slug: "choosing-hrms-10-100-employees",
    title: "How to choose an HRMS for 10–100 employees",
    metaTitle: "Choosing an HRMS for 10–100 Employees in India — Buyer Checklist",
    metaDescription:
      "A buyer checklist for Indian companies with 10–100 employees: must-have modules, payroll checks, security questions, rollout steps and pricing questions to ask.",
    ogDescription:
      "What a 10–100 person Indian company actually needs from an HRMS, with a checklist of questions to ask every vendor.",
    excerpt:
      "Teams between 10 and 100 employees have specific needs: not an enterprise suite, not a bare attendance app. Use this checklist to compare options on substance.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 7,
    sections: [
      {
        id: "needs",
        heading: "What a 10–100 person team actually needs",
        blocks: [
          {
            type: "paragraph",
            text: "At this size, HR is usually one or two people wearing several hats. The system must be simple enough for them to run without a consultant, but strict enough that payroll and employee data do not depend on manual checks.",
          },
          {
            type: "list",
            items: [
              "A reliable employee record that every module reads from.",
              "Attendance that handles shifts, holidays, corrections and exceptions without spreadsheet reconciliation.",
              "Leave balances with accrual, approvals and a visible team calendar.",
              "Employee self-service on phones, so requests stop arriving in personal chat.",
              "Payroll for the Indian statutory context if payroll is run in-house.",
              "Role-based permissions and clear data isolation.",
            ],
          },
        ],
      },
      {
        id: "checklist",
        heading: "Vendor checklist",
        blocks: [
          { type: "subheading", text: "Core HR and attendance" },
          {
            type: "list",
            items: [
              "Can employees correct a missed punch, and does the approval chain show who approved it?",
              "Can you configure shifts, weekly offs and holiday calendars per location or team?",
              "Does attendance feed payroll loss-of-pay automatically?",
            ],
          },
          { type: "subheading", text: "Payroll (if in-house)" },
          {
            type: "list",
            items: [
              "Are PF, ESI, professional tax and TDS versioned rule packs rather than hard-coded formulas?",
              "Can the preparer approve their own pay run, or is maker-checker enforced?",
              "Are validation blockers such as negative net pay or missing bank details checked before approval?",
              "Can you export bank advice, PF ECR, ESI and PT files and TDS outputs from the paid run?",
            ],
          },
          { type: "subheading", text: "Security and data" },
          {
            type: "list",
            items: [
              "Is tenant data isolated at the database layer, not only filtered in the application UI?",
              "Are permissions re-checked on every request?",
              "Is there an audit log, and can you export data to CSV without asking support?",
              "Is multi-factor authentication available?",
            ],
          },
          { type: "subheading", text: "Commercial and rollout" },
          {
            type: "list",
            items: [
              "Is pricing per employee per month, with a free tier or trial to test the workflow?",
              "Can you import employees from CSV, and is there help for migration?",
              "What does support include, and what is the official support channel?",
            ],
          },
        ],
      },
      {
        id: "mistakes",
        heading: "Common buying mistakes",
        blocks: [
          {
            type: "paragraph",
            text: "The first mistake is buying for features you will not use for a year. Recruitment and performance can wait; attendance, leave and payroll accuracy cannot.",
          },
          {
            type: "paragraph",
            text: "The second is treating payroll as a simple salary calculator. Ask for a parallel run on your own salary structures before switching, and check how statutory changes are tracked and versioned.",
          },
          {
            type: "paragraph",
            text: "The third is ignoring data portability. If exporting your data is hard or costs extra, you have lost negotiating power later.",
          },
        ],
      },
      {
        id: "rollout",
        heading: "A sane rollout plan",
        blocks: [
          {
            type: "list",
            items: [
              "Week 1: import employees, set reporting managers, departments and locations.",
              "Week 2: configure shifts, holidays and leave policies; invite employees.",
              "Week 3: run attendance and leave in parallel with your current method.",
              "Week 4: if payroll is in-house, run a parallel payroll month and compare payslips before switching.",
              "After that, add recruitment or performance only when the core records are clean.",
            ],
          },
        ],
      },
    ],
    faqs: [
      {
        q: "Should a 20-person company buy an enterprise HRMS?",
        a: "Usually no. Pick a system that covers records, attendance, leave and payroll cleanly and that you can run without a consultant. Enterprise features can be added when you actually need them.",
      },
      {
        q: "How long does a small HRMS rollout take?",
        a: "A focused rollout for employee records, attendance and leave can be done in a few weeks. Adding payroll is safer with a parallel month against your existing output.",
      },
    ],
    related: [
      { label: "HRMS for small businesses in India", href: "/hrms-for-small-business-india" },
      { label: "HRMS pricing and total cost guide", href: "/guides/hrms-pricing-total-cost-calculator" },
      { label: "Pricing", href: "/pricing" },
    ],
  },
  {
    slug: "biometric-attendance-integration-guide",
    title: "Biometric attendance integration: a practical guide",
    metaTitle: "Biometric Attendance Integration Guide for Indian Offices",
    metaDescription:
      "How biometric attendance integration works: device mapping, punch ingestion, shift rules, corrections, failure handling and feeding attendance into payroll.",
    ogDescription:
      "A practical guide to connecting ZKTeco/eSSL, Matrix or Hikvision devices to an attendance and payroll workflow without spreadsheet rework.",
    excerpt:
      "A device on the door is only the start. Here is what good integration looks like — from user mapping and failed events to payroll loss-of-pay.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 6,
    sections: [
      {
        id: "layers",
        heading: "The four layers of biometric attendance",
        blocks: [
          {
            type: "paragraph",
            text: "Teams often talk about \"biometric attendance\" as one feature. In practice it has four layers, and problems usually happen at the joins between them.",
          },
          {
            type: "list",
            items: [
              "Device layer: the terminal records a finger or face template and a timestamp. It knows a device user id, not an employee record.",
              "Ingestion layer: punches are pulled from or pushed by the device and stored as raw events with a processing result.",
              "Attendance layer: raw events are interpreted using employee mapping, shifts, weekly offs, holidays and correction approvals.",
              "Payroll layer: final attendance determines loss of pay and overtime inputs for the pay period.",
            ],
          },
        ],
      },
      {
        id: "mapping",
        heading: "Employee mapping is where most setups break",
        blocks: [
          {
            type: "paragraph",
            text: "If device user id 27 is not linked to the right employee, the punch either disappears or lands on the wrong person. A good implementation keeps unmapped events visible as failures instead of silently dropping them.",
          },
          {
            type: "paragraph",
            text: "Plan for joiners, leavers and re-enrolled fingers. When an employee leaves, remove or reassign the device id. When a new employee joins, complete the mapping before their first shift. Review failed and unmapped events weekly, not at month end.",
          },
        ],
      },
      {
        id: "rules",
        heading: "Turning raw punches into attendance",
        blocks: [
          {
            type: "paragraph",
            text: "Raw punches are facts; attendance is a policy decision. A shift template says when work starts and ends, a weekly off or holiday says whether a day is expected, and grace or late rules decide how exceptions are treated.",
          },
          {
            type: "paragraph",
            text: "Missed punches will happen. Employees should be able to raise a correction request, and an approver should see the original punches next to the requested change. In WorkZen HR, approved corrections update the attendance record and are permission-checked and audited.",
          },
        ],
      },
      {
        id: "failures",
        heading: "Handle failures on purpose",
        blocks: [
          {
            type: "list",
            items: [
              "Device offline: know how long the terminal buffers punches and when data will catch up.",
              "Duplicate events: ingestion should be safe to retry without double-counting a punch.",
              "Unmapped employee: surface the event for review with the device id and timestamp.",
              "Time zone and clock drift: verify device time and office time zone, especially with multiple branches.",
              "Payroll cut-off: finalise corrections before the pay run, and make late changes go through a controlled correction rather than editing attendance silently.",
            ],
          },
        ],
      },
      {
        id: "payroll",
        heading: "Connecting attendance to payroll",
        blocks: [
          {
            type: "paragraph",
            text: "When attendance and payroll share the same employee record, approved loss of pay from the pay period flows into salary computation directly. That removes the last spreadsheet step: exporting device data, matching it with leave and typing LOP into a salary sheet.",
          },
          {
            type: "paragraph",
            text: "WorkZen HR includes device ingestion for ZKTeco/eSSL, Matrix and Hikvision in the attendance module, and web punch is available in the same workspace for employees without a device.",
          },
        ],
      },
    ],
    faqs: [
      {
        q: "Which device brands does WorkZen HR support?",
        a: "WorkZen HR has ingestion connectors for ZKTeco/eSSL, Matrix and Hikvision devices. Confirm your exact model during a demo or onboarding.",
      },
      {
        q: "What happens if a punch cannot be matched to an employee?",
        a: "The event is kept as a failure with its device identifier and timestamp so you can fix the mapping and reprocess it, instead of losing the punch silently.",
      },
    ],
    related: [
      { label: "Biometric attendance software", href: "/biometric-attendance-software" },
      { label: "Payroll software in India", href: "/payroll-software-india" },
      { label: "Monthly Indian payroll checklist", href: "/guides/monthly-indian-payroll-processing-checklist" },
    ],
  },
  {
    slug: "monthly-indian-payroll-processing-checklist",
    title: "Monthly Indian payroll processing checklist",
    metaTitle: "Monthly Indian Payroll Processing Checklist — Step by Step",
    metaDescription:
      "A practical month-end payroll checklist for Indian companies: inputs, attendance and LOP, statutory deductions, validation, maker-checker approval, payment, lock and filings.",
    ogDescription:
      "A repeatable month-end payroll checklist covering inputs, validation, approval, payment and filings for Indian companies.",
    excerpt:
      "A repeatable checklist reduces payroll mistakes. Use this sequence for inputs, attendance, statutory checks, approval, payment and filings.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 7,
    sections: [
      {
        id: "inputs",
        heading: "1. Freeze inputs before the run",
        blocks: [
          {
            type: "list",
            items: [
              "New joiners: employee code, joining date, salary structure, bank account, IFSC, PAN and UAN where applicable.",
              "Exits and final settlements: last working day, full-and-final components, notice pay and leave encashment.",
              "Salary revisions: effective-dated structure updates, with arrears calculated for the period they apply to.",
              "Loans and advances: EMI schedules and any manual adjustments, with approval.",
              "Tax declarations and proofs: investment declarations and proof approvals for TDS projection.",
              "Reimbursements: approved expense claims that should be paid with payroll.",
            ],
          },
        ],
      },
      {
        id: "attendance",
        heading: "2. Close attendance and leave",
        blocks: [
          {
            type: "list",
            items: [
              "Review unmapped or failed biometric events and reprocess them.",
              "Approve pending punch corrections and leave requests before the cut-off.",
              "Check work-from-home and holiday rules where they affect working days.",
              "Confirm loss-of-pay (LOP) days per employee against approved records.",
            ],
          },
        ],
      },
      {
        id: "compute",
        heading: "3. Compute and validate the run",
        blocks: [
          {
            type: "paragraph",
            text: "Create the pay run for the period and pay group. Before looking at totals, clear validation blockers. Typical blockers are negative net pay, missing employee payroll profile, missing UAN where PF applies, or missing bank account/IFSC details.",
          },
          {
            type: "paragraph",
            text: "Then review gross, deductions and net pay against the previous month. Look for unexplained changes in headcount, arrears, LOP or statutory totals. Investigate before approving; do not edit values outside the structure and rules without a reason.",
          },
        ],
      },
      {
        id: "statutory",
        heading: "4. Review statutory calculations",
        blocks: [
          {
            type: "paragraph",
            text: "Check that the active rule pack matches the current financial year and any official notification that applies. Review PF, ESI, professional tax and TDS totals at the run level as well as exceptions such as employees near thresholds or with exemptions.",
          },
          {
            type: "paragraph",
            text: "Statutory rates, ceilings and slabs change through government notifications. Always verify current rules with the official notifications and your tax advisor; WorkZen HR versions rule packs but does not provide legal or tax advice.",
          },
        ],
      },
      {
        id: "approve-pay",
        heading: "5. Approve, pay and lock",
        blocks: [
          {
            type: "list",
            items: [
              "Submit the run for approval after validation passes.",
              "A different authorised approver signs off (maker-checker).",
              "Record payment per employee and export bank advice for the bank.",
              "Mark the run paid and review the generated accounting journal if you sync to accounting.",
              "Lock the run. Reversal is blocked once locked; changes need a controlled correction or off-cycle run.",
            ],
          },
        ],
      },
      {
        id: "after",
        heading: "6. After payment",
        blocks: [
          {
            type: "list",
            items: [
              "Distribute payslips through employee self-service.",
              "Export PF ECR, ESI and professional-tax files for filing.",
              "Record TDS challans and export return data; keep Form 16 support ready at year end.",
              "Update the payroll register and reconcile the bank debit against recorded payments.",
            ],
          },
        ],
      },
    ],
    faqs: [
      {
        q: "Why does WorkZen HR block payroll approval for negative net pay?",
        a: "Negative net pay usually means deductions exceed earnings, often because of a loan EMI or a missing component. The validation report flags blocker errors and requires them to be resolved before the run can be approved.",
      },
      {
        q: "Can the same person prepare and approve payroll?",
        a: "No. Maker-checker is enforced: the preparer or processor cannot approve their own run. A different authorised approver must sign off.",
      },
    ],
    references: [
      { label: "Employees' Provident Fund Organisation (EPFO)", url: "https://www.epfo.gov.in/" },
      { label: "Employees' State Insurance Corporation (ESIC)", url: "https://www.esic.gov.in/" },
      { label: "Income Tax Department of India", url: "https://www.incometax.gov.in/" },
    ],
    related: [
      { label: "Payroll software in India", href: "/payroll-software-india" },
      { label: "PF, ESI, professional tax and TDS explained", href: "/guides/pf-esi-professional-tax-tds-explained" },
      { label: "Payroll software for small businesses", href: "/payroll-software-for-small-business-india" },
    ],
  },
  {
    slug: "pf-esi-professional-tax-tds-explained",
    title: "PF, ESI, professional tax and TDS explained",
    metaTitle: "PF, ESI, Professional Tax and TDS Explained for Employers",
    metaDescription:
      "A plain-language overview of PF, ESI, professional tax and TDS for Indian employers: what each deduction is, how payroll applies it, and what to verify with official notifications.",
    ogDescription:
      "What PF, ESI, professional tax and TDS each are, how they show up on an Indian payslip, and why rule versions matter.",
    excerpt:
      "Four deductions dominate Indian payroll. This guide explains each in plain language for founders and office managers, without hard-coded rates that can go stale.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 7,
    sections: [
      {
        id: "pf",
        heading: "Provident Fund (PF)",
        blocks: [
          {
            type: "paragraph",
            text: "PF is a retirement savings contribution, usually split between an employee share and an employer share, with part of the employer share diverted to the Employee Pension Scheme and a small EDLI component. Contributions are calculated on eligible wages as defined by the scheme, often subject to a statutory wage ceiling for the statutory minimum.",
          },
          {
            type: "paragraph",
            text: "On a payslip, PF appears as a deduction from the employee and a cost to the employer. For filing, employers typically use the ECR (Electronic Challan cum Return). Check current rates, ceilings and wage definitions with the official EPFO notifications; WorkZen HR applies the active versioned rule pack.",
          },
        ],
      },
      {
        id: "esi",
        heading: "Employee State Insurance (ESI)",
        blocks: [
          {
            type: "paragraph",
            text: "ESI covers eligible employees in notified areas and establishments, providing medical and cash benefits. It is contribution-based, with a wage threshold for coverage and employee and employer rates. Eligibility is normally assessed on wages and rounded according to the scheme's rules.",
          },
          {
            type: "paragraph",
            text: "Because the threshold and rates can change through notifications, payroll should read them from a versioned rule pack rather than a remembered number. Verify the current threshold and rates on the official ESIC website before relying on them.",
          },
        ],
      },
      {
        id: "pt",
        heading: "Professional tax (PT)",
        blocks: [
          {
            type: "paragraph",
            text: "Professional tax is a state-level tax on employment or profession. States that levy it have their own slabs, monthly or annual caps, and sometimes special rules such as a different deduction in the last month of the financial year. Some states do not levy PT at all.",
          },
          {
            type: "paragraph",
            text: "This means a multi-state employer needs per-state configuration, not one slab table. WorkZen HR supports state professional-tax slabs, February special amounts and annual caps against year-to-date deductions; confirm your state's current schedule with the state government notification or your advisor.",
          },
        ],
      },
      {
        id: "tds",
        heading: "TDS on salary",
        blocks: [
          {
            type: "paragraph",
            text: "Employers deduct tax at source (TDS) on salary under the Income-tax Act, estimating the employee's annual tax and spreading the deduction across the remaining months. The estimate depends on the tax regime chosen, slab rates, standard deduction, rebate and marginal relief, and Chapter VI-A deductions and exemptions the employee is eligible for.",
          },
          {
            type: "paragraph",
            text: "Employees submit investment declarations and proofs during the year; payroll projects tax against those and adjusts monthly TDS. At year end, employers issue Form 16. Rates, slabs and rebate amounts change with Finance Acts and the Income-tax Act's current provisions, so always verify the active rules with the official Finance Act or your tax advisor.",
          },
        ],
      },
      {
        id: "payroll",
        heading: "Why versioned rule packs matter",
        blocks: [
          {
            type: "list",
            items: [
              "A mid-year rate or ceiling change should not rewrite the payslips of earlier months.",
              "Each payslip should trace to the exact rule version used to compute it.",
              "A validation report should catch missing UAN, PAN or bank details before approval.",
              "Exports such as PF ECR, ESI and PT files should use the same rounded values the engine computed.",
            ],
          },
          {
            type: "paragraph",
            text: "WorkZen HR models these statutory components as configurable, versioned rule packs and generates filing-ready export files from the paid run. The company and its advisor remain responsible for reviewing final filings.",
          },
        ],
      },
    ],
    faqs: [
      {
        q: "Does WorkZen HR file statutory returns for us?",
        a: "No. WorkZen HR computes the deductions and generates export files (PF ECR, ESI and PT files, TDS challans and return outputs) from the paid run. Your team or advisor reviews and files them with the authorities.",
      },
      {
        q: "Are the rates and slabs on this page current?",
        a: "This page deliberately avoids hard-coded rates and slabs because they change. Check official government notifications or consult your tax advisor, and confirm that the active rule pack in WorkZen matches the current financial year.",
      },
    ],
    references: [
      { label: "Employees' Provident Fund Organisation (EPFO)", url: "https://www.epfo.gov.in/" },
      { label: "Employees' State Insurance Corporation (ESIC)", url: "https://www.esic.gov.in/" },
      { label: "Income Tax Department of India", url: "https://www.incometax.gov.in/" },
    ],
    related: [
      { label: "Payroll software in India", href: "/payroll-software-india" },
      { label: "Monthly Indian payroll checklist", href: "/guides/monthly-indian-payroll-processing-checklist" },
      { label: "Product evidence", href: "/evidence" },
    ],
  },
  {
    slug: "hrms-pricing-total-cost-calculator",
    title: "HRMS pricing and total-cost calculator: how to compare plans",
    metaTitle: "HRMS Pricing and Total-Cost Calculator Guide for India",
    metaDescription:
      "How to calculate the real cost of an HRMS in India: per-employee licence, modules, payroll add-ons, implementation time, reconciliation hours and hidden extras.",
    ogDescription:
      "A practical way to compare HRMS pricing: licence cost plus the hours and add-ons that do not appear on the quote.",
    excerpt:
      "The sticker price is only part of the cost. Use this framework to compare an HRMS quote on total cost for your team size.",
    published: "2026-12-19",
    updated: "2026-12-19",
    readingMinutes: 6,
    sections: [
      {
        id: "formula",
        heading: "The total-cost formula",
        blocks: [
          {
            type: "paragraph",
            text: "Total annual cost = licence cost + module add-ons + implementation and migration time + monthly admin hours + any integration or custom-domain fees. Compare vendors on this complete number, not the headline per-employee price.",
          },
          {
            type: "list",
            items: [
              "Licence cost: per-employee monthly price × headcount × 12. Remember that headcount grows; check how the price steps at higher seat bands.",
              "Module add-ons: is payroll included, or does it cost extra? Are recruitment, performance, documents and expenses separate?",
              "Annual billing: some plans give two months free on annual billing. Compare effective monthly cost, not just the monthly list price.",
              "Implementation: who imports employees, configures shifts and leave, and runs the parallel payroll month?",
              "Admin hours: estimate the HR and finance hours spent on reconciliation before and after the switch.",
              "Hidden extras: storage limits, custom domain charges, support tiers, data export fees and charges per statutory export.",
            ],
          },
        ],
      },
      {
        id: "example",
        heading: "A worked example for a 25-person company",
        blocks: [
          {
            type: "paragraph",
            text: "Take a 25-employee company that needs HR records, attendance, leave, self-service and Indian payroll. WorkZen HR lists Starter as free for up to 10 employees and Professional at ₹149 per employee per month (INR, exclusive of taxes) with payroll and more modules included. Current prices and seat limits are always on the pricing page.",
          },
          {
            type: "paragraph",
            text: "At the list price, 25 employees on Professional is about ₹3,725 per month before taxes. Compare that with a separate HR tool plus payroll tool plus the HR person's two days of month-end reconciliation. The single-workspace option often wins on time even before the licence difference.",
          },
        ],
      },
      {
        id: "questions",
        heading: "Questions to ask before signing",
        blocks: [
          {
            type: "list",
            items: [
              "What exactly is included at my headcount, and what triggers a higher seat band?",
              "Is payroll included, and does it cover PF, ESI, professional tax, TDS and statutory exports?",
              "Can I export all employee data to CSV if I leave, without an extra fee?",
              "What support is included, through which channel, and what is the response expectation?",
              "Is there a free plan or trial so I can test attendance and leave with my own team before paying?",
              "Are custom domains, extra storage or additional modules priced separately?",
            ],
          },
        ],
      },
      {
        id: "start-small",
        heading: "Start small, measure, then upgrade",
        blocks: [
          {
            type: "paragraph",
            text: "The cheapest plan is the one you do not outgrow in two months, and the most expensive is the one your team does not use. Start with the modules that remove the most monthly work — usually attendance and leave — measure the time saved, then add payroll and other modules when the workflow is stable.",
          },
        ],
      },
    ],
    faqs: [
      {
        q: "How much does WorkZen HR cost per employee?",
        a: "Starter is free for up to 10 employees. Paid plans are billed per employee per month in INR, exclusive of taxes; see the pricing page for the live plan prices and what each plan includes.",
      },
      {
        q: "Does annual billing cost less?",
        a: "Eligible plans offer annual billing with two months free. The pricing page shows the current monthly and yearly prices.",
      },
    ],
    related: [
      { label: "Pricing", href: "/pricing" },
      { label: "HRMS for small businesses in India", href: "/hrms-for-small-business-india" },
      { label: "Choosing an HRMS for 10–100 employees", href: "/guides/choosing-hrms-10-100-employees" },
    ],
  },
];

export function findGuide(slug: string): GuideArticle | undefined {
  return GUIDES.find((guide) => guide.slug === slug);
}

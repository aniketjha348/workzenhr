// Acme recruitment, performance, documents, notifications and tenant audit samples.
import { join } from "path"
import { mkdirSync, writeFileSync } from "fs"
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"

export async function seedAcmeExtras(acmeId: string, storageRoot: string, depts: Record<string, string>, emps: Record<string, string>, lts: Record<string, string>, year: number) {
  // recruitment
  const jobDefs = [
    { title: "Senior Frontend Engineer", dept: "Engineering", loc: "Bengaluru", openings: 2, min: 70000, max: 95000, status: "OPEN", desc: "Own our design-system and dashboard experience. React, TypeScript, Next.js." },
    { title: "Backend Engineer (Go)", dept: "Engineering", loc: "Remote (India)", openings: 1, min: 65000, max: 85000, status: "OPEN", desc: "Build high-throughput payroll calculation pipelines." },
    { title: "Product Designer", dept: "Design", loc: "Bengaluru", openings: 1, min: 55000, max: 72000, status: "OPEN", desc: "Craft premium, accessible HR workflows end-to-end." },
    { title: "Enterprise Account Executive", dept: "Sales", loc: "Mumbai", openings: 3, min: 60000, max: 90000, status: "OPEN", desc: "Mid-market and enterprise SaaS sales." },
    { title: "QA Automation Engineer", dept: "Engineering", loc: "Ahmedabad", openings: 1, min: 45000, max: 60000, status: "ON_HOLD", desc: "Playwright-based test automation." },
  ] as const
  const jobs: string[] = []
  for (const j of jobDefs) {
    const { dept, loc, min, max, desc, ...rest } = j
    const row = await db.jobOpening.create({ data: { tenantId: acmeId, ...rest, location: loc, minSalary: min, maxSalary: max, description: desc, departmentId: depts[dept], hiringManagerId: dept === "Engineering" ? emps["Nair"] : dept === "Sales" ? emps["Kulkarni"] : emps["Sharma"] } })
    jobs.push(row.id)
  }
  const candDefs = [
    ["Nikhil", "Agarwal", "APPLIED"], ["Ritika", "Saxena", "APPLIED"], ["Imran", "Sheikh", "APPLIED"], ["Ayesha", "Malik", "APPLIED"],
    ["Tarun", "Bhatia", "SCREENING"], ["Shreya", "Bansal", "SCREENING"], ["Aditya", "Chopra", "SCREENING"],
    ["Manasi", "Deshpande", "INTERVIEW"], ["Yash", "Trivedi", "INTERVIEW"], ["Pooja", "Arora", "INTERVIEW"],
    ["Rahul", "Sethi", "OFFER"], ["Gaurav", "Malhotra", "HIRED"], ["Naina", "Suri", "REJECTED"],
  ] as const
  const candIds: Record<string, string> = {}
  for (let i = 0; i < candDefs.length; i++) {
    const [f, l, st] = candDefs[i]
    const email = `${f.toLowerCase()}.${l.toLowerCase()}@gmail.com`
    const c = await db.candidate.create({
      data: { tenantId: acmeId, firstName: f, lastName: l, email, phone: `+91 7${Math.floor(rand() * 9e8 + 1e8)}`, source: pick(["CAREER_PAGE", "REFERRAL", "LINKEDIN", "AGENCY"]), resumeName: `${f}_${l}_Resume.pdf` },
    })
    candIds[l] = c.id
    const jobIdx = i % 4
    const rating = st === "HIRED" ? 5 : st === "REJECTED" ? 2 : st === "OFFER" ? 4 : 4 - Math.floor(rand() * 2)
    const app = await db.application.create({
      data: { tenantId: acmeId, jobOpeningId: jobs[jobIdx], candidateId: c.id, stage: st, rating, notes: st === "REJECTED" ? "Strong on tools, weak on system design." : null, appliedAt: d(-(10 + i * 3)) },
    })
    if (st === "INTERVIEW") {
      await db.interview.create({
        data: { tenantId: acmeId, applicationId: app.id, round: 1, scheduledFor: iso(d(1 + Math.floor(rand() * 5))).replace(/Z.*/, "") + "T10:30", mode: "VIDEO", status: "SCHEDULED", interviewerId: emps["Nair"] },
      })
    }
    if (st === "HIRED" || st === "OFFER") {
      await db.interview.create({
        data: { tenantId: acmeId, applicationId: app.id, round: 2, scheduledFor: iso(d(-6)).replace(/T.*/, "") + "T15:00", mode: "ONSITE", status: "COMPLETED", interviewerId: emps["Nair"], rating: 4, feedback: "Excellent problem solving and communication. Recommend.", completedAt: d(-6) },
      })
    }
  }

  // performance
  const reviewEmps = ["Reddy", "Iyer", "Singh", "Das", "Patel", "Menon", "Gupta", "Rao"]
  for (let i = 0; i < reviewEmps.length; i++) {
    const last = reviewEmps[i]
    const done = i < 3
    await db.performanceReview.create({
      data: {
        tenantId: acmeId, employeeId: emps[last], reviewerId: emps["Nair"], cycle: `FY${year}-H2`,
        status: done ? "COMPLETED" : "ACTIVE",
        selfRating: done ? 4 : null, managerRating: done ? [4, 5, 3][i] : null, overallRating: done ? [4, 5, 3][i] : null,
        strengths: done ? "Consistent delivery, strong ownership." : null,
        improvements: done ? "Delegate more; improve documentation habits." : null,
        summary: done ? "Solid half-year overall. Ready for larger scope." : null,
        dueDate: fmt(d(done ? -4 : 12)), completedAt: done ? d(-4) : null,
      },
    })
  }
  const goalDefs = [
    ["Reddy", "Ship design-system v2", 80, "ACTIVE"], ["Reddy", "Reduce p95 latency by 20%", 45, "ACTIVE"],
    ["Iyer", "Migrate billing to new ledger", 60, "ACTIVE"], ["Singh", "Close 40 support tickets/month", 72, "ACTIVE"],
    ["Das", "Launch employee onboarding flow", 95, "ACHIEVED"], ["Patel", "Automate regression suite", 55, "AT_RISK"],
    ["Menon", "Close ₹40L new ARR this quarter", 30, "ACTIVE"], ["Gupta", "Month-end close in 3 days", 40, "ACTIVE"],
    ["Rao", "Research ESS dashboard refresh", 88, "ACHIEVED"], ["Nair", "Hire 4 engineers", 25, "ACTIVE"],
  ] as const
  for (const [last, title, progress, status] of goalDefs) {
    await db.goal.create({
      data: { tenantId: acmeId, employeeId: emps[last], title, description: `Quarterly objective — ${title}`, progress, status, metric: "Completion %", dueDate: fmt(d(30)) },
    })
  }
  // announcements
  const annDefs = [
    { title: "Quarterly town-hall on Friday", body: "Join us at 4 PM in the Atrium for the quarterly business review, roadmap preview and Q&A with the leadership team.", priority: "NORMAL", audience: "ALL", pub: -2 },
    { title: "New group medical policy live", body: "Our upgraded group medical insurance is effective from this month. Sum insured is now ₹7.5L per family. Policy documents are available in the Documents section.", priority: "HIGH", audience: "ALL", pub: -6 },
    { title: "Appraisal cycle opens next week", body: "The FY appraisal cycle opens Monday. Please complete self-reviews before the deadline. Managers will schedule 1:1s automatically.", priority: "HIGH", audience: "ALL", pub: -1 },
    { title: "Engineering offsite — team building", body: "Engineering team offsite confirmed for the last Friday of this month at Nandi Hills. Details from Kavya.", priority: "NORMAL", audience: "DEPARTMENT", dept: "Engineering", pub: -3 },
  ] as Array<{ title: string; body: string; priority: "NORMAL" | "HIGH" | "URGENT"; audience: "ALL" | "DEPARTMENT"; dept?: string; pub: number }>
  for (const a of annDefs) {
    await db.announcement.create({
      data: { tenantId: acmeId, title: a.title, body: a.body, priority: a.priority, audience: a.audience, departmentId: a.dept ? depts[a.dept] : null, publishedAt: d(a.pub), createdBy: "hr@acme.com" },
    })
  }

  // documents (3 with real files)
  const acmeStore = join(storageRoot, acmeId)
  mkdirSync(acmeStore, { recursive: true })
  const realDocs: Array<[string, string, string]> = [
    ["employee-handbook.txt", "ACME INDUSTRIES — EMPLOYEE HANDBOOK\n\n1. Welcome\n2. Code of conduct\n3. Working hours & leave policy\n4. Benefits\n5. Security & IT policy\n\n(Seeded demo document)", "Employee Handbook"],
    ["leave-policy.txt", "ACME INDUSTRIES — LEAVE POLICY\n\nEarned leave: 15 days\nCasual leave: 12 days\nSick leave: 10 days\nEncashment rules per offer letter.\n\n(Seeded demo document)", "Leave Policy"],
    ["it-security-policy.txt", "ACME INDUSTRIES — IT SECURITY POLICY\n\nPassword hygiene, device policy, VPN usage, incident reporting.\n\n(Seeded demo document)", "IT Security Policy"],
  ]
  for (const [fname, content, name] of realDocs) {
    writeFileSync(join(acmeStore, fname), content, "utf8")
    await db.documentFile.create({
      data: { tenantId: acmeId, name, category: "POLICY", fileName: fname, mimeType: "text/plain", sizeBytes: content.length, accessLevel: "SELF", uploadedBy: "hr@acme.com", issuedOn: fmt(d(-60)) },
    })
  }
  const docDefs = [
    { name: "Offer Letter — Vikram Singh", category: "OFFER_LETTER", emp: "Singh", access: "HR", issued: fmt(d(-510)) },
    { name: "Offer Letter — Ananya Das", category: "OFFER_LETTER", emp: "Das", access: "HR", issued: fmt(d(-300)) },
    { name: "Aadhaar — Vikram Singh", category: "ID_PROOF", emp: "Singh", access: "HR", issued: fmt(d(-510)) },
    { name: "PAN — Ananya Das", category: "ID_PROOF", emp: "Das", access: "HR", issued: fmt(d(-300)) },
    { name: "NDA — All Employees", category: "CONTRACT", access: "ADMIN_ONLY", issued: fmt(d(-700)) },
    { name: "Pending: Pan Card — Dev Patel", category: "ID_PROOF", emp: "Patel", access: "HR", expires: fmt(d(9)) },
  ] as Array<{ name: string; category: "OFFER_LETTER" | "CONTRACT" | "ID_PROOF" | "CERTIFICATE" | "POLICY" | "OTHER"; emp?: string; access: "ADMIN_ONLY" | "HR" | "MANAGER" | "SELF"; issued?: string; expires?: string }>
  for (const doc of docDefs) {
    await db.documentFile.create({
      data: { tenantId: acmeId, name: doc.name, category: doc.category, employeeId: doc.emp ? emps[doc.emp] : null, accessLevel: doc.access, issuedOn: doc.issued, expiresOn: doc.expires, uploadedBy: "hr@acme.com" },
    })
  }

  // notifications (per user)
  const notifDefs = [
    { email: "manager@acme.com", title: "Leave request awaiting approval", body: "Vikram Singh applied for Casual Leave (2 days).", kind: "WARNING" },
    { email: "hr@acme.com", title: "Leave request awaiting approval", body: "Ananya Das applied for Sick Leave (2 days).", kind: "WARNING" },
    { email: "hr@acme.com", title: "Document expiring soon", body: "Pan Card — Dev Patel expires in 9 days.", kind: "WARNING" },
    { email: "owner@acme.com", title: "Payroll draft ready", body: `Payroll for ${monthKey(0)} is drafted and awaiting approval.`, kind: "INFO" },
    { email: "payroll@acme.com", title: "Payroll draft ready", body: `Payroll for ${monthKey(0)} is drafted and awaiting approval.`, kind: "INFO" },
    { email: "recruiter@acme.com", title: "Interviews this week", body: "3 interviews are scheduled for the Senior Frontend Engineer role.", kind: "INFO" },
    { email: "employee@acme.com", title: "Payslip published", body: `Your payslip for ${monthKey(-1)} is available in ESS → Payslips.`, kind: "SUCCESS", read: d(-1) },
    { email: "employee@acme.com", title: "New announcement", body: "Appraisal cycle opens next week.", kind: "INFO", read: d(-1) },
  ] as Array<{ email: string; title: string; body: string; kind: "INFO" | "SUCCESS" | "WARNING" | "ERROR"; read?: Date }>
  for (const n of notifDefs) {
    const u = await db.tenantUser.findFirst({ where: { tenantId: acmeId, email: n.email } })
    if (u) await db.notificationMsg.create({ data: { tenantId: acmeId, tenantUserId: u.id, title: n.title, body: n.body, kind: n.kind, readAt: n.read ?? null, createdAt: d(-2) } })
  }

  // tenant audit log samples
  const taud: Array<[string, string, string, string, string | null]> = [
    ["hr@acme.com", "HR_ADMIN", "employee.created", "Employee", emps["Das"]],
    ["hr@acme.com", "HR_ADMIN", "leave.approved", "LeaveRequest", null],
    ["payroll@acme.com", "PAYROLL_ADMIN", "payroll.processed", "PayrollRun", null],
    ["owner@acme.com", "OWNER", "payroll.approved", "PayrollRun", null],
    ["recruiter@acme.com", "RECRUITER", "candidate.stage_changed", "Application", null],
    ["hr@acme.com", "HR_ADMIN", "announcement.published", "Announcement", null],
  ]
  for (const [email, role, action, et, eid] of taud) {
    await db.tenantAuditLog.create({ data: { tenantId: acmeId, actorEmail: email, actorRole: role, action, entityType: et, entityId: eid, createdAt: d(-Math.floor(rand() * 20)) } })
  }
}

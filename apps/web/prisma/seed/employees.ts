// Acme tenant: departments, designations, employees, users, shifts and leave setup.
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today, type EmpSeed } from "./helpers"
import { hashPassword } from "../../src/lib/server/passwords"

export async function seedAcmeOrganization(acmeId: string) {
  // departments & designations
  const deptDefs = [
    { name: "Engineering", description: "Product engineering, platform and QA" },
    { name: "Sales", description: "Revenue, partnerships and growth" },
    { name: "People", description: "HR operations and talent" },
    { name: "Finance", description: "Accounting, payroll and compliance" },
    { name: "Design", description: "Product design and brand" },
    { name: "Operations", description: "IT, facilities and support" },
  ]
  const depts: Record<string, string> = {}
  for (const dd of deptDefs) {
    const row = await db.department.create({ data: { tenantId: acmeId, ...dd } })
    depts[dd.name] = row.id
  }
  const desigDefs = [
    { title: "Chief Executive Officer", level: 10 }, { title: "Chief Technology Officer", level: 10 },
    { title: "Engineering Manager", level: 7 }, { title: "Senior Software Engineer", level: 6 },
    { title: "Software Engineer", level: 4 }, { title: "QA Engineer", level: 4 },
    { title: "Sales Manager", level: 7 }, { title: "Account Executive", level: 4 },
    { title: "HR Manager", level: 7 }, { title: "HR Executive", level: 4 },
    { title: "Finance Manager", level: 7 }, { title: "Accountant", level: 4 },
    { title: "Product Designer", level: 5 }, { title: "IT Support Engineer", level: 3 },
  ]
  const desigs: Record<string, string> = {}
  for (const dd of desigDefs) {
    const row = await db.designation.create({ data: { tenantId: acmeId, ...dd, departmentId: dd.title.includes("CEO") ? null : null } })
    desigs[dd.title] = row.id
  }
  // employees
  const empDefs: EmpSeed[] = [
    { first: "Aarav", last: "Mehta", designation: "Chief Executive Officer", dept: "Engineering", joinYearsAgo: 6.5, dob: "1984-03-14", gross: 240000, gender: "MALE", loc: "Bengaluru" },
    { first: "Rohan", last: "Sharma", designation: "Chief Technology Officer", dept: "Engineering", managerLast: "Mehta", joinYearsAgo: 5.8, dob: "1986-07-02", gross: 195000, gender: "MALE", loc: "Bengaluru" },
    { first: "Kavya", last: "Nair", designation: "Engineering Manager", dept: "Engineering", managerLast: "Sharma", joinYearsAgo: 4.2, dob: "1990-09-21", gross: 145000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Arjun", last: "Reddy", designation: "Senior Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 3.4, dob: "1992-01-30", gross: 92000, gender: "MALE", loc: "Bengaluru" },
    { first: "Priya", last: "Iyer", designation: "Senior Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 2.9, dob: "1993-05-11", gross: 88000, gender: "FEMALE", loc: "Pune" },
    { first: "Vikram", last: "Singh", designation: "Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 1.4, dob: "1996-11-08", gross: 52000, gender: "MALE", loc: "Bengaluru" },
    { first: "Ananya", last: "Das", designation: "Software Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 0.8, dob: "1997-08-19", gross: 48000, gender: "FEMALE", loc: "Remote" },
    { first: "Dev", last: "Patel", designation: "QA Engineer", dept: "Engineering", managerLast: "Nair", joinYearsAgo: 2.1, dob: "1994-02-27", gross: 56000, gender: "MALE", loc: "Ahmedabad" },
    { first: "Neha", last: "Kulkarni", designation: "Sales Manager", dept: "Sales", managerLast: "Mehta", joinYearsAgo: 3.8, dob: "1988-12-05", gross: 118000, gender: "FEMALE", loc: "Mumbai" },
    { first: "Karthik", last: "Menon", designation: "Account Executive", dept: "Sales", managerLast: "Kulkarni", joinYearsAgo: 1.9, dob: "1993-06-23", gross: 64000, gender: "MALE", loc: "Mumbai" },
    { first: "Sneha", last: "Joshi", designation: "HR Manager", dept: "People", managerLast: "Mehta", joinYearsAgo: 4.6, dob: "1989-04-17", gross: 105000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Meera", last: "Pillai", designation: "HR Executive", dept: "People", managerLast: "Joshi", joinYearsAgo: 1.2, dob: "1995-10-02", gross: 44000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Rajesh", last: "Kumar", designation: "Finance Manager", dept: "Finance", managerLast: "Mehta", joinYearsAgo: 5.1, dob: "1985-09-30", gross: 132000, gender: "MALE", loc: "Bengaluru" },
    { first: "Sanjay", last: "Gupta", designation: "Accountant", dept: "Finance", managerLast: "Kumar", joinYearsAgo: 2.6, dob: "1991-07-15", gross: 58000, gender: "MALE", loc: "Delhi" },
    { first: "Divya", last: "Rao", designation: "Product Designer", dept: "Design", managerLast: "Sharma", joinYearsAgo: 2.3, dob: "1994-03-09", gross: 78000, gender: "FEMALE", loc: "Bengaluru" },
    { first: "Ravi", last: "Teja", designation: "IT Support Engineer", dept: "Operations", managerLast: "Mehta", joinYearsAgo: 0.3, dob: "1999-05-06", gross: 18500, gender: "MALE", loc: "Hyderabad" },
  ]
  const emps: Record<string, string> = {} // lastName -> id
  const empList: { id: string; lastName: string; gross: number; dept: string }[] = []
  let codeN = 1
  for (const e of empDefs) {
    const joining = new Date(today.getFullYear(), today.getMonth() - Math.round(e.joinYearsAgo * 12) + 2, 12)
    const row = await db.employee.create({
      data: {
        tenantId: acmeId, employeeCode: `ACME-E${String(codeN++).padStart(3, "0")}`,
        firstName: e.first, lastName: e.last, email: `${e.first.toLowerCase()}.${e.last.toLowerCase()}@acme.com`,
        phone: `+91 9${Math.floor(rand() * 9e8 + 1e8)}`, dob: e.dob, gender: e.gender,
        departmentId: depts[e.dept], designationId: desigs[e.designation],
        joiningDate: fmt(joining), employmentStatus: "ACTIVE", employmentType: "FULL_TIME",
        workLocation: e.loc, address: pick(["Indiranagar, Bengaluru", "Koramangala, Bengaluru", "Powai, Mumbai", "Kalyani Nagar, Pune"]),
        bloodGroup: pick(["A+", "B+", "O+", "AB+"]), maritalStatus: pick(["Single", "Married"]),
        emergencyContact: JSON.stringify({ name: pick(["Spouse", "Parent", "Sibling"]), relation: pick(["Spouse", "Father", "Mother", "Sibling"]), phone: `+91 8${Math.floor(rand() * 9e8 + 1e8)}` }),
      },
    })
    emps[e.last] = row.id
    empList.push({ id: row.id, lastName: e.last, gross: e.gross, dept: e.dept })
  }
  // set managers + department heads
  for (const e of empDefs) {
    if (e.managerLast) await db.employee.update({ where: { id: emps[e.last] }, data: { managerId: emps[e.managerLast] } })
  }
  await db.department.updateMany({ where: { tenantId: acmeId, name: "Engineering" }, data: { headId: emps["Sharma"] } })
  await db.department.updateMany({ where: { tenantId: acmeId, name: "Sales" }, data: { headId: emps["Kulkarni"] } })
  await db.department.updateMany({ where: { tenantId: acmeId, name: "People" }, data: { headId: emps["Joshi"] } })
  await db.department.updateMany({ where: { tenantId: acmeId, name: "Finance" }, data: { headId: emps["Kumar"] } })
  await db.department.updateMany({ where: { tenantId: acmeId, name: "Design" }, data: { headId: emps["Rao"] } })
  // tenant users (workspace accounts)
  const userDefs = [
    { email: "owner@acme.com", name: "Aarav Mehta", role: "OWNER", emp: "Mehta" },
    { email: "hr@acme.com", name: "Sneha Joshi", role: "HR_ADMIN", emp: "Joshi" },
    { email: "payroll@acme.com", name: "Rajesh Kumar", role: "PAYROLL_ADMIN", emp: "Kumar" },
    { email: "recruiter@acme.com", name: "Meera Pillai", role: "RECRUITER", emp: "Pillai" },
    { email: "employee@acme.com", name: "Vikram Singh", role: "EMPLOYEE", emp: "Singh" },
    { email: "manager@acme.com", name: "Kavya Nair", role: "DEPT_MANAGER", emp: "Nair" },
  ] as const
  const pw = hashPassword("Acme@123")
  for (const u of userDefs) {
    await db.tenantUser.create({ data: { tenantId: acmeId, email: u.email, name: u.name, passwordHash: pw, role: u.role, status: "ACTIVE", employeeId: emps[u.emp] } })
  }
  // shifts
  for (const s of [
    { name: "General (9–6)", startTime: "09:00", endTime: "18:00", breakMinutes: 45, graceMinutes: 15 },
    { name: "Early (7–4)", startTime: "07:00", endTime: "16:00", breakMinutes: 45, graceMinutes: 15 },
    { name: "Late (11–8)", startTime: "11:00", endTime: "20:00", breakMinutes: 45, graceMinutes: 15 },
  ]) await db.shift.create({ data: { tenantId: acmeId, ...s } })
  // leave types + balances
  const ltDefs = [
    { code: "EL", name: "Earned / Privileged Leave", annualDays: 15, paid: true },
    { code: "CL", name: "Casual Leave", annualDays: 12, paid: true },
    { code: "SL", name: "Sick Leave", annualDays: 10, paid: true },
    { code: "LWP", name: "Leave Without Pay", annualDays: 0, paid: false },
  ]
  const lts: Record<string, string> = {}
  for (const lt of ltDefs) {
    const row = await db.leaveType.create({ data: { tenantId: acmeId, ...lt } })
    lts[lt.code] = row.id
  }
  const year = today.getFullYear()
  for (const el of empList) {
    for (const lt of ltDefs.filter((l) => l.code !== "LWP")) {
      await db.leaveBalance.create({ data: { tenantId: acmeId, employeeId: el.id, leaveTypeId: lts[lt.code], year, entitled: lt.annualDays, used: 0 } })
    }
  }
  return { depts, desigs, empDefs, emps, empList, lts, ltDefs, year }
}

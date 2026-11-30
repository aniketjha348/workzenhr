// Pure pre-lock payroll validation blockers. No DB access.
export interface ValidationEmployee {
  employeeId: string
  employeeCode: string
  netPay: number
  previousNetPay?: number | null
  pan?: string | null
  uan?: string | null
  bankAccountNumber?: string | null
  bankIfsc?: string | null
}

export interface ValidationFlag {
  employeeId: string
  code: "NEGATIVE_NET" | "MISSING_PAN" | "MISSING_UAN" | "MISSING_BANK" | "HIGH_VARIANCE"
  message: string
  blocking: boolean
}

export function validatePayRunRows(rows: ValidationEmployee[]): ValidationFlag[] {
  const flags: ValidationFlag[] = []
  for (const row of rows) {
    if (row.netPay < 0) flags.push({ employeeId: row.employeeId, code: "NEGATIVE_NET", message: `${row.employeeCode}: net pay is negative`, blocking: true })
    if (!row.pan?.trim()) flags.push({ employeeId: row.employeeId, code: "MISSING_PAN", message: `${row.employeeCode}: PAN is missing`, blocking: true })
    if (!row.uan?.trim()) flags.push({ employeeId: row.employeeId, code: "MISSING_UAN", message: `${row.employeeCode}: UAN is missing`, blocking: true })
    if (!row.bankAccountNumber?.trim() || !row.bankIfsc?.trim()) flags.push({ employeeId: row.employeeId, code: "MISSING_BANK", message: `${row.employeeCode}: bank account or IFSC is missing`, blocking: true })
    if (row.previousNetPay != null && row.previousNetPay > 0) {
      const variance = Math.abs(row.netPay - row.previousNetPay) / row.previousNetPay
      if (variance > 0.2) flags.push({ employeeId: row.employeeId, code: "HIGH_VARIANCE", message: `${row.employeeCode}: net pay changed by more than 20%`, blocking: true })
    }
  }
  return flags
}

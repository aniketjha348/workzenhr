// Minimal RFC-4180-ish CSV utilities (no external dependency)
export function parseCsv(text: string): string[][] {
  const rows: string[][] = []
  let row: string[] = []
  let field = ""
  let inQuotes = false
  for (let i = 0; i < text.length; i++) {
    const ch = text[i]
    if (inQuotes) {
      if (ch === '"') {
        if (text[i + 1] === '"') { field += '"'; i++ } else inQuotes = false
      } else field += ch
    } else if (ch === '"') {
      inQuotes = true
    } else if (ch === ",") {
      row.push(field.trim()); field = ""
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && text[i + 1] === "\n") i++
      row.push(field.trim()); field = ""
      if (row.some((c) => c !== "")) rows.push(row)
      row = []
    } else field += ch
  }
  row.push(field.trim())
  if (row.some((c) => c !== "")) rows.push(row)
  return rows
}

export function toCsv(headers: string[], rows: Array<Array<string | number | null | undefined>>): string {
  const esc = (v: string | number | null | undefined) => {
    let s = v == null ? "" : String(v)
    // Defensive sanitization: Prevent CSV Formula Injection (OWASP CWE-1236)
    // Prefix formulas starting with =, +, -, @, \t, \r with single quote '
    if (/^[=+\-@\t\r]/.test(s)) {
      s = `'${s}`
    }
    return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
  }
  return [headers.map(esc).join(","), ...rows.map((r) => r.map(esc).join(","))].join("\r\n")
}

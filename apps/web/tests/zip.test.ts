import { describe, expect, test } from "bun:test"
import { crc32, createZip, dosDateTime } from "../src/lib/server/zip"

const u16 = (b: Uint8Array, off: number) => b[off] | (b[off + 1] << 8)
const u32 = (b: Uint8Array, off: number) => (u16(b, off) | (u16(b, off + 2) << 16)) >>> 0

describe("ZIP-01 dependency-free zip writer", () => {
  test("crc32 matches the standard check vector", () => {
    const bytes = new TextEncoder().encode("123456789")
    expect(crc32(bytes)).toBe(0xcbf43926)
    expect(crc32(new Uint8Array(0))).toBe(0)
  })

  test("builds a structurally valid zip with stored entries", () => {
    const a = new TextEncoder().encode("payslip A")
    const b = new TextEncoder().encode("payslip B contents")
    const zip = createZip([
      { name: "payslip-WZ-001-2026-01.pdf", data: a },
      { name: "payslip-WZ-002-2026-01.pdf", data: b },
    ])

    // end of central directory: entry counts and offsets line up
    const eocdSig = zip.length - 22
    expect(u32(zip, eocdSig)).toBe(0x06054b50)
    expect(u16(zip, eocdSig + 8)).toBe(2) // entries on this disk
    expect(u16(zip, eocdSig + 10)).toBe(2) // total entries

    // first local header: stored method, sizes and CRC match the payload
    expect(u32(zip, 0)).toBe(0x04034b50)
    expect(u16(zip, 8)).toBe(0) // method stored
    expect(u32(zip, 14)).toBe(crc32(a))
    expect(u32(zip, 18)).toBe(a.length)
    expect(u32(zip, 22)).toBe(a.length)
    const nameLen = u16(zip, 26)
    const dataStart = 30 + nameLen
    expect(new TextDecoder().decode(zip.slice(dataStart, dataStart + a.length))).toBe("payslip A")

    // central directory references both entries with correct offsets
    const cdOffset = u32(zip, eocdSig + 16)
    expect(u32(zip, cdOffset)).toBe(0x02014b50)
    expect(u32(zip, cdOffset + 16)).toBe(crc32(a))
    expect(u32(zip, cdOffset + 42)).toBe(0) // first local header at 0
  })

  test("duplicate entry names are suffixed, never silently overwritten", () => {
    const zip = createZip([
      { name: "payslip-X.pdf", data: new Uint8Array([1]) },
      { name: "payslip-X.pdf", data: new Uint8Array([2]) },
      { name: "payslip-X.pdf", data: new Uint8Array([3]) },
    ])
    const text = new TextDecoder().decode(zip)
    expect(text).toContain("payslip-X.pdf")
    expect(text).toContain("payslip-X (2).pdf")
    expect(text).toContain("payslip-X (3).pdf")
  })

  test("dos date/time encodes within the 1980+ field widths", () => {
    const { time, date } = dosDateTime(new Date(2026, 0, 15, 10, 30, 20))
    expect((date >> 9) + 1980).toBe(2026)
    expect((date >> 5) & 0x0f).toBe(1)
    expect(date & 0x1f).toBe(15)
    expect((time >> 11) & 0x1f).toBe(10)
    expect((time >> 5) & 0x3f).toBe(30)
  })
})

// Minimal dependency-free ZIP writer (stored / uncompressed entries).
// Payslip PDFs are a few KB each, so compression is unnecessary — the stored
// method keeps this module small, auditable and testable.

/** CRC-32 (IEEE 802.3, reflected). */
const CRC_TABLE = (() => {
  const table = new Uint32Array(256)
  for (let n = 0; n < 256; n++) {
    let c = n
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    table[n] = c >>> 0
  }
  return table
})()

export function crc32(data: Uint8Array): number {
  let crc = 0xffffffff
  for (let i = 0; i < data.length; i++) crc = CRC_TABLE[(crc ^ data[i]) & 0xff] ^ (crc >>> 8)
  return (crc ^ 0xffffffff) >>> 0
}

export interface ZipEntry {
  /** Entry name, forward slashes, no leading slash. */
  name: string
  data: Uint8Array
}

class ByteWriter {
  private chunks: number[] = []
  u16(value: number) { this.chunks.push(value & 0xff, (value >>> 8) & 0xff) }
  u32(value: number) { this.chunks.push(value & 0xff, (value >>> 8) & 0xff, (value >>> 16) & 0xff, (value >>> 24) & 0xff) }
  bytes(data: Uint8Array) { for (const byte of data) this.chunks.push(byte) }
  ascii(text: string) { for (let i = 0; i < text.length; i++) this.chunks.push(text.charCodeAt(i) & 0xff) }
  get length() { return this.chunks.length }
  build(): Uint8Array { return new Uint8Array(this.chunks) }
}

/** DOS date/time (local, 2-second resolution) from a JS Date. */
export function dosDateTime(date: Date): { time: number; date: number } {
  return {
    time: (date.getHours() << 11) | (date.getMinutes() << 5) | Math.floor(date.getSeconds() / 2),
    date: (((date.getFullYear() - 1980) & 0x7f) << 9) | ((date.getMonth() + 1) << 5) | date.getDate(),
  }
}

/**
 * Build a ZIP archive with stored (uncompressed) entries. Names must be unique;
 * duplicates are suffixed ` (2)`, ` (3)`, … before the extension so a bulk
 * export can never silently overwrite an employee's payslip.
 */
export function createZip(entries: ZipEntry[], now = new Date()): Uint8Array {
  const { time, date } = dosDateTime(now)
  const writer = new ByteWriter()
  const central: Array<{ name: string; crc: number; size: number; offset: number }> = []
  const usedNames = new Set<string>()

  for (const entry of entries) {
    let name = entry.name.replace(/^\/+/, "")
    if (usedNames.has(name)) {
      const dot = name.lastIndexOf(".")
      const base = dot > 0 ? name.slice(0, dot) : name
      const ext = dot > 0 ? name.slice(dot) : ""
      let counter = 2
      while (usedNames.has(`${base} (${counter})${ext}`)) counter++
      name = `${base} (${counter})${ext}`
    }
    usedNames.add(name)

    const crc = crc32(entry.data)
    const offset = writer.length
    // local file header
    writer.u32(0x04034b50)
    writer.u16(20) // version needed
    writer.u16(0) // flags
    writer.u16(0) // method: stored
    writer.u16(time)
    writer.u16(date)
    writer.u32(crc)
    writer.u32(entry.data.length) // compressed
    writer.u32(entry.data.length) // uncompressed
    writer.u16(name.length)
    writer.u16(0) // extra len
    writer.ascii(name)
    writer.bytes(entry.data)
    central.push({ name, crc, size: entry.data.length, offset })
  }

  const centralOffset = writer.length
  for (const entry of central) {
    writer.u32(0x02014b50)
    writer.u16(20) // version made by
    writer.u16(20) // version needed
    writer.u16(0) // flags
    writer.u16(0) // method: stored
    writer.u16(time)
    writer.u16(date)
    writer.u32(entry.crc)
    writer.u32(entry.size)
    writer.u32(entry.size)
    writer.u16(entry.name.length)
    writer.u16(0) // extra len
    writer.u16(0) // comment len
    writer.u16(0) // disk number
    writer.u16(0) // internal attrs
    writer.u32(0) // external attrs
    writer.u32(entry.offset)
    writer.ascii(entry.name)
  }
  const centralSize = writer.length - centralOffset

  // end of central directory
  writer.u32(0x06054b50)
  writer.u16(0) // disk
  writer.u16(0) // cd disk
  writer.u16(central.length)
  writer.u16(central.length)
  writer.u32(centralSize)
  writer.u32(centralOffset)
  writer.u16(0) // comment len

  return writer.build()
}

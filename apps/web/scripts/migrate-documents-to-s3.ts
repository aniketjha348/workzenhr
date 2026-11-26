import { readFile } from "node:fs/promises"
import { dirname, resolve, sep } from "node:path"
import { fileURLToPath } from "node:url"
import { platformDb } from "../src/lib/db"
import { putDocument } from "../src/lib/server/storage"

async function main() {
  const dryRun = process.argv.includes("--dry-run")
  if (!dryRun && !process.env.S3_BUCKET_NAME) throw new Error("S3_BUCKET_NAME is required")
  const storageRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..", "db", "storage")
  const documents = await platformDb.documentFile.findMany({ where: { fileName: { not: null } } })
  let migrated = 0
  let missing = 0
  for (const document of documents) {
    if (!document.fileName || document.fileName.includes("/")) continue
    const localPath = resolve(storageRoot, document.tenantId, document.fileName)
    if (!localPath.startsWith(storageRoot + sep)) {
      console.warn(`Skipping unsafe path for document ${document.id}`)
      continue
    }
    let data: Buffer
    try {
      data = await readFile(localPath)
    } catch {
      missing++
      console.warn(`Missing local file for document ${document.id}: ${localPath}`)
      continue
    }
    const key = `${document.tenantId}/${document.fileName}`
    if (!dryRun) {
      await putDocument(key, data, document.mimeType || "application/octet-stream")
      await platformDb.documentFile.update({ where: { id: document.id }, data: { fileName: key } })
    }
    migrated++
  }
  console.log(`${dryRun ? "[DRY RUN] Would migrate" : "Migrated"} ${migrated} legacy documents to S3 (${missing} missing locally)`)
}

main()
  .catch((error) => {
    console.error(error)
    process.exitCode = 1
  })
  .finally(async () => {
    await platformDb.$disconnect()
  })

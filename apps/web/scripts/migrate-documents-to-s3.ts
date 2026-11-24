import { readFile } from "node:fs/promises"
import { join } from "node:path"
import { platformDb } from "../src/lib/db"
import { putDocument } from "../src/lib/server/storage"

async function main() {
  if (!process.env.S3_BUCKET_NAME) throw new Error("S3_BUCKET_NAME is required")
  const documents = await platformDb.documentFile.findMany({ where: { fileName: { not: null } } })
  let migrated = 0
  for (const document of documents) {
    if (!document.fileName || document.fileName.includes("/")) continue
    const localPath = join(process.cwd(), "db", "storage", document.tenantId, document.fileName)
    const data = await readFile(localPath)
    const key = `${document.tenantId}/${document.fileName}`
    await putDocument(key, data, document.mimeType || "application/octet-stream")
    await platformDb.documentFile.update({ where: { id: document.id }, data: { fileName: key } })
    migrated++
  }
  console.log(`Migrated ${migrated} legacy documents to S3`)
}

main()
  .catch((error) => {
    console.error(error)
    process.exitCode = 1
  })
  .finally(async () => {
    await platformDb.$disconnect()
  })

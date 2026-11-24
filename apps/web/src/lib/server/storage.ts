import { mkdir, readFile, unlink, writeFile } from "node:fs/promises"
import { join, resolve } from "node:path"
import { DeleteObjectCommand, GetObjectCommand, PutObjectCommand, S3Client } from "@aws-sdk/client-s3"

const localRoot = resolve(process.cwd(), "db", "storage")
let s3: S3Client | null = null

function s3Client(): S3Client {
  if (!s3) s3 = new S3Client({ region: process.env.S3_REGION || process.env.AWS_REGION || "ap-south-1" })
  return s3
}

function hasS3(): boolean {
  return !!process.env.S3_BUCKET_NAME
}

function localPath(key: string): string {
  const path = resolve(localRoot, key)
  if (!path.startsWith(`${localRoot}${process.platform === "win32" ? "\\" : "/"}`)) throw new Error("Invalid storage key")
  return path
}

export async function putDocument(key: string, data: Buffer, mimeType: string): Promise<void> {
  if (hasS3()) {
    await s3Client().send(new PutObjectCommand({ Bucket: process.env.S3_BUCKET_NAME, Key: key, Body: data, ContentType: mimeType }))
    return
  }
  if (process.env.NODE_ENV === "production" && process.env.ALLOW_LOCAL_DOCUMENT_STORAGE !== "true") throw new Error("S3_BUCKET_NAME is required for document storage in production")
  const path = localPath(key)
  await mkdir(join(path, ".."), { recursive: true })
  await writeFile(path, data)
}

export async function getDocument(key: string, tenantId?: string): Promise<Buffer> {
  if (hasS3()) {
    try {
      const result = await s3Client().send(new GetObjectCommand({ Bucket: process.env.S3_BUCKET_NAME, Key: key }))
      if (!result.Body) throw new Error("Stored document has no body")
      return Buffer.from(await result.Body.transformToByteArray())
    } catch (error) {
      if (!tenantId || key.includes("/") || process.env.ALLOW_LOCAL_DOCUMENT_STORAGE !== "true") throw error
      return readFile(localPath(`${tenantId}/${key}`))
    }
  }
  return readFile(localPath(tenantId && !key.includes("/") ? `${tenantId}/${key}` : key))
}

export async function deleteDocument(key: string, tenantId?: string): Promise<void> {
  if (hasS3() && (key.includes("/") || process.env.ALLOW_LOCAL_DOCUMENT_STORAGE !== "true")) {
    await s3Client().send(new DeleteObjectCommand({ Bucket: process.env.S3_BUCKET_NAME, Key: key }))
    return
  }
  await unlink(localPath(tenantId && !key.includes("/") ? `${tenantId}/${key}` : key)).catch((error: NodeJS.ErrnoException) => {
    if (error.code !== "ENOENT") throw error
  })
}

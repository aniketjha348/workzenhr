# AWS Cutover Implementation Plan (Node/NestJS → Java/Next)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the running WorkZenHR app (NestJS/Fastify on ECS + Vite on Cloudflare Pages) with this repo's Spring Boot backend and Next.js frontend on the same AWS infrastructure, reusing old credentials, with no data migration (no users exist).

**Architecture:** New backend and frontend run as ECS Fargate services behind the existing ALB; Cloudflare keeps DNS and proxies to the ALB with a new `workzenhr.in + *.workzenhr.in` ACM cert; the old stack stays intact until the new one is verified, then DNS is switched last.

**Tech Stack:** Spring Boot 3.5.16 (Java 25), Next.js 16.5 (standalone, Node 22 image), PostgreSQL (Neon), ElastiCache Redis 7, AWS ECS Fargate / ALB / ECR / Secrets Manager / ACM, Cloudflare DNS.

**Spec:** `docs/superpowers/specs/2026-12-14-aws-cutover-design.md`

## Global Constraints

- AWS account `040356032709`, region `ap-south-1`. GitHub org repos (`workzenhr/*`) are **never pushed to** during this plan.
- Never destroy the old Neon database, old ECS task-definition revisions, the Pages project, or old secrets before Task 11's stable window.
- Never print secret values to the console or into chat; read them into shell variables only.
- ECR tags are immutable: use the exact tag from Task 5 and never reuse it.
- The repo working tree contains the user's own uncommitted work: **never `git add -A` / `git add .`**; stage only the files a task names. Ops tasks (no source files) make no commits.
- Old app stays serving production until Task 10 (DNS switch).

## Review Focus

The failure modes most likely to bite, each pinned to a task's test/verification:

1. **Flyway `V2` cannot `ALTER ROLE ... BYPASSRLS` on Neon** → Task 3 proves or rejects this on a throwaway DB before anything production-shaped happens.
2. **Spring refuses to boot on prod profile (missing env)** → Task 3 starts with the full prod env set; Task 6 reads the ECS logs for the refusal line.
3. **ALB health check path/port mismatch → ECS deployment rollback loop** → Task 6 verifies TG health on `:8081/actuator/health/readiness` before declaring success.
4. **Cloudflare SSL mode mismatch (flexible vs ALB HTTPS) → redirect loop / 526** → Task 9 sets Full (strict) and curl-verifies each host.
5. **Build-time `NEXT_PUBLIC_BASE_DOMAIN` missing → wrong host classification in the browser** → Task 2 bakes it into the image and greps the built assets.

---

### Task 1: S3 document-storage driver (TDD)

**Files:**
- Modify: `backend/pom.xml`
- Modify: `backend/src/main/java/com/workzenhr/modules/documents/application/DocumentStorageService.java`
- Modify: `backend/src/main/java/com/workzenhr/modules/documents/infrastructure/LocalDocumentStorageService.java`
- Create: `backend/src/main/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageService.java`
- Create: `backend/src/main/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageConfig.java`
- Create: `backend/src/test/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageServiceTest.java`
- Modify: `backend/src/main/resources/application.yml`

**Interfaces:**
- Consumes: `DocumentStorageService` port (`put/get/delete/presignDownloadUrl/generateKey`), `StoredObject(key, content, contentType, size)`, `BusinessException(code, status, message)`.
- Produces: `S3DocumentStorageService(S3Client, S3Presigner, String bucket)`; static `int clampTtl(int seconds)`; interface static `String assertSafeKey(String key)`; interface default `String generateKey(String tenantId, String fileName)`; config properties `workzenhr.documents.storage-driver` (`local|s3`, default `local`), `workzenhr.documents.s3.bucket`, `workzenhr.documents.s3.region`.

- [ ] **Step 1: Add the AWS SDK dependency to `backend/pom.xml`**

Add a property `<aws.sdk.version>2.29.0</aws.sdk.version>` next to `<java.version>` and this dependency after `springdoc-openapi`:

```xml
<dependency>
    <groupId>software.amazon.awssdk</groupId>
    <artifactId>s3</artifactId>
    <version>${aws.sdk.version}</version>
</dependency>
```

- [ ] **Step 2: Write the failing tests**

In `S3DocumentStorageServiceTest` (JUnit 5, Mockito, AssertJ):

```java
@ExtendWith(MockitoExtension.class)
class S3DocumentStorageServiceTest {
    @Mock S3Client s3;
    @Mock S3Presigner presigner;
    S3DocumentStorageService service;

    @BeforeEach
    void setUp() { service = new S3DocumentStorageService(s3, presigner, "test-bucket"); }

    @Test
    void putStoresObjectAndReturnsMetadata() {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        StoredObject stored = service.put("t1/file.txt", content, "text/plain");
        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(req.capture(), any(RequestBody.class));
        assertThat(req.getValue().bucket()).isEqualTo("test-bucket");
        assertThat(req.getValue().key()).isEqualTo("t1/file.txt");
        assertThat(req.getValue().contentType()).isEqualTo("text/plain");
        assertThat(stored.key()).isEqualTo("t1/file.txt");
        assertThat(stored.content()).isEqualTo(content);
        assertThat(stored.size()).isEqualTo(5);
    }

    @Test
    void getReturnsBytesAndContentType() {
        byte[] content = "abc".getBytes(StandardCharsets.UTF_8);
        ResponseBytes<GetObjectResponse> bytes = ResponseBytes.fromByteArray(
                GetObjectResponse.builder().contentType("application/pdf").build(), content);
        when(s3.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(bytes);
        StoredObject got = service.get("t1/doc.pdf");
        assertThat(got.content()).isEqualTo(content);
        assertThat(got.contentType()).isEqualTo("application/pdf");
    }

    @Test
    void getMissingKeyThrowsNotFound() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("missing").build());
        assertThatThrownBy(() -> service.get("t1/none"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void deleteMissingKeyIsNotAnError() {
        doThrow(NoSuchKeyException.builder().message("missing").build())
                .when(s3).deleteObject(any(DeleteObjectRequest.class));
        assertThatCode(() -> service.delete("t1/none")).doesNotThrowAnyException();
    }

    @Test
    void presignReturnsSignedUrl() {
        PresignedGetObjectRequest signed = mock(PresignedGetObjectRequest.class);
        when(signed.url()).thenReturn(URI.create("https://s3.example/signed").toURL());
        when(presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(signed);
        assertThat(service.presignDownloadUrl("t1/doc.pdf", 300)).isEqualTo("https://s3.example/signed");
    }

    @Test
    void clampTtlKeepsRange() {
        assertThat(S3DocumentStorageService.clampTtl(0)).isEqualTo(300);
        assertThat(S3DocumentStorageService.clampTtl(10)).isEqualTo(60);
        assertThat(S3DocumentStorageService.clampTtl(300)).isEqualTo(300);
        assertThat(S3DocumentStorageService.clampTtl(9999)).isEqualTo(3600);
    }

    @Test
    void generateKeyIsTenantPrefixedAndSanitised() {
        String key = service.generateKey("tenant-1", "my invoice?.pdf");
        assertThat(key).startsWith("tenant-1/").endsWith("my_invoice_.pdf");
    }

    @Test
    void rejectsTraversalKeys() {
        for (String bad : new String[]{"../etc/passwd", "a/../b", "\\abs", "/abs"}) {
            assertThatThrownBy(() -> service.get(bad))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("INVALID_KEY"));
        }
    }
}
```

- [ ] **Step 3: Run the tests to verify they fail**

Run: `cd backend; .\mvnw.cmd test -Dtest=S3DocumentStorageServiceTest`
Expected: compilation error (`S3DocumentStorageService` does not exist).

- [ ] **Step 4: Move the shared key helpers into the interface**

In `DocumentStorageService`, add (keeping the existing javadoc):

```java
/** Reject blank/absolute/backslash keys and empty or ".." segments. */
static String assertSafeKey(String key) {
    if (key == null || key.isBlank() || key.contains("\\") || key.startsWith("/")) {
        throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: " + key);
    }
    for (String segment : key.split("/")) {
        if (segment.isEmpty() || segment.equals("..")) {
            throw new BusinessException("INVALID_KEY", 400, "Invalid storage key: " + key);
        }
    }
    return key;
}

/** Build a tenant-prefixed storage key for an upload ({@code "{tenantId}/{uuid}-{safeName}"}). */
default String generateKey(String tenantId, String fileName) { /* body moved verbatim from LocalDocumentStorageService.generateKey */ }
```

In `LocalDocumentStorageService`, delete its `generateKey` override, and make `resolveKey` start with `assertSafeKey(key)` before the path resolution (keep the existing normalized-path-under-base check and `invalidKey` messages).

- [ ] **Step 5: Implement `S3DocumentStorageService`**

```java
@Service
@ConditionalOnProperty(name = "workzenhr.documents.storage-driver", havingValue = "s3")
public class S3DocumentStorageService implements DocumentStorageService {
    static final int DEFAULT_PRESIGN_TTL_SECONDS = 300;
    static final int MIN_PRESIGN_TTL_SECONDS = 60;
    static final int MAX_PRESIGN_TTL_SECONDS = 3600;

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    public S3DocumentStorageService(S3Client s3, S3Presigner presigner,
            @Value("${workzenhr.documents.s3.bucket}") String bucket) { ... }

    static int clampTtl(int seconds) {
        if (seconds <= 0) return DEFAULT_PRESIGN_TTL_SECONDS;
        return Math.max(MIN_PRESIGN_TTL_SECONDS, Math.min(MAX_PRESIGN_TTL_SECONDS, seconds));
    }
    // put: assertSafeKey -> s3.putObject(PutObjectRequest(bucket,key,contentType,serverSideEncryption(AES256)), RequestBody.fromBytes)
    // get: assertSafeKey -> s3.getObjectAsBytes(...); catch NoSuchKeyException -> BusinessException("NOT_FOUND",404,...)
    // delete: assertSafeKey -> s3.deleteObject(...); catch NoSuchKeyException -> ignore
    // presignDownloadUrl: assertSafeKey -> presigner.presignGetObject(GetObjectPresignRequest with Duration.ofSeconds(clampTtl(n))).url().toString()
}
```

Also annotate `LocalDocumentStorageService` with
`@ConditionalOnProperty(name = "workzenhr.documents.storage-driver", havingValue = "local", matchIfMissing = true)`.

- [ ] **Step 6: Add `S3DocumentStorageConfig`**

```java
@Configuration
@ConditionalOnProperty(name = "workzenhr.documents.storage-driver", havingValue = "s3")
class S3DocumentStorageConfig {
    @Bean S3Client s3Client(@Value("${workzenhr.documents.s3.region}") String region) {
        return S3Client.builder().region(Region.of(region)).build();
    }
    @Bean S3Presigner s3Presigner(@Value("${workzenhr.documents.s3.region}") String region) {
        return S3Presigner.builder().region(Region.of(region)).build();
    }
}
```

(Default credentials chain = the ECS task role in production.)

- [ ] **Step 7: Add config properties to `application.yml`**

Under `workzenhr:` add:

```yaml
  documents:
    # Local filesystem by default; "s3" selects the S3 driver (bucket/region below).
    storage-driver: ${STORAGE_DRIVER:local}
    s3:
      bucket: ${S3_BUCKET:}
      region: ${S3_REGION:ap-south-1}
```

- [ ] **Step 8: Run the tests to verify they pass**

Run: `cd backend; .\mvnw.cmd test -Dtest=S3DocumentStorageServiceTest`
Expected: `BUILD SUCCESS`, 8 tests, 0 failures.

- [ ] **Step 9: Run the full backend gate**

Run: `cd backend; .\mvnw.cmd test`
Expected: `BUILD SUCCESS`, ArchUnit green.

- [ ] **Step 10: Commit only the touched files**

```bash
git add backend/pom.xml backend/src/main/resources/application.yml \
  backend/src/main/java/com/workzenhr/modules/documents/application/DocumentStorageService.java \
  backend/src/main/java/com/workzenhr/modules/documents/infrastructure/LocalDocumentStorageService.java \
  backend/src/main/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageService.java \
  backend/src/main/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageConfig.java \
  backend/src/test/java/com/workzenhr/modules/documents/infrastructure/S3DocumentStorageServiceTest.java
git commit -m "feat(documents): S3 storage driver behind STORAGE_DRIVER"
```

---

### Task 2: Bake `NEXT_PUBLIC_BASE_DOMAIN` into the frontend image

**Files:**
- Modify: `frontend/Dockerfile`

**Interfaces:**
- Consumes: `next build` inlines `NEXT_PUBLIC_BASE_DOMAIN` (read by `frontend/src/config/app.ts`, `host-topology.ts`).
- Produces: image build arg `NEXT_PUBLIC_BASE_DOMAIN`.

- [ ] **Step 1: Add the build arg**

In the builder stage, next to `ARG BACKEND_URL`:

```dockerfile
# Host topology is inlined at build time; must match the backend tenant suffix.
ARG NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in
ENV NEXT_PUBLIC_BASE_DOMAIN=$NEXT_PUBLIC_BASE_DOMAIN
```

- [ ] **Step 2: Verify the value is baked into the build**

Run: `cd frontend; docker build --build-arg NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in -t workzenhr-frontend:verify .`
Then: `docker run --rm --entrypoint sh workzenhr-frontend:verify -c "grep -rl 'workzenhr.in' .next/static/chunks | head -n 3"`
Expected: build succeeds and at least one chunk path is printed.

---

### Task 3: Local go/no-go gate (tests, build, prod-profile boot on a throwaway Neon DB)

**Files:** none (verification only).

**Interfaces:**
- Consumes: Tasks 1–2.
- Produces: go/no-go evidence; the proven fallback decision for Flyway-on-Neon.

- [ ] **Step 1: Frontend typecheck + build**

Run: `cd frontend; bun install; bun run typecheck; bun run build`
Expected: both exit 0. (Local Node v27 alpha is outside `>=20 <27`; if the local build fails only because of Node, record it and use the Docker build from Task 2 as the proof instead.)

- [ ] **Step 2: Create a throwaway database on Neon**

Via the Neon MCP (project `cold-silence-26942574`, default branch, default database):
`tools.Neon.run_sql({ project_id: "cold-silence-26942574", sql: "CREATE DATABASE workzenhr_flyway_proof" })`
Expected: `totalRowCount: 0`, no error.

- [ ] **Step 3: Boot the backend with the prod profile against the throwaway DB**

```powershell
$u = [uri]$dsn; $user = $u.UserInfo.Split(':')[0]; $pass = $u.UserInfo.Split(':')[1]
$b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Fill($b)
$env:DB_URL="jdbc:postgresql://$($u.Host)/workzenhr_flyway_proof?sslmode=require"
$env:DB_USERNAME=$user; $env:DB_PASSWORD=$pass
$env:WORKZENHR_TENANT_SUFFIX="workzenhr.in"; $env:WORKZENHR_TENANT_ADMIN_HOST="platform.workzenhr.in"
$env:WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY=[Convert]::ToBase64String($b)
$env:SPRING_PROFILES_ACTIVE="prod"
cd backend; .\mvnw.cmd spring-boot:run
```

If boot fails trying to reach Redis, start a local one first:
`docker run -d --rm -p 6379:6379 redis:7-alpine` and set `$env:REDIS_HOST="localhost"; $env:REDIS_PORT="6379"`.

Expected: `Successfully applied 43 migrations` (V1..V43) and `Started ...Application` before you stop it with Ctrl+C.

- [ ] **Step 4: If `V2` fails on `ALTER ROLE ... BYPASSRLS`**

Stock PostgreSQL forbids it for non-superusers. Documented fallback: run the whole chain on a local Docker Postgres 16 (superuser), then `pg_dump --schema-only --no-owner` and restore into Neon; create `workzenhr_app`/`workzenhr_platform` manually and re-run `V2`'s grants section. If `workzenhr_platform` cannot get `BYPASSRLS` on Neon, stop and report: the platform-scope design must change (option: platform paths run as the owner role instead of `SET LOCAL ROLE`). Never edit an applied migration.

- [ ] **Step 5: Drop the throwaway DB**

`tools.Neon.run_sql({ project_id: "cold-silence-26942574", sql: "DROP DATABASE workzenhr_flyway_proof" })` (run from the default database, after stopping the backend).

---

### Task 4: Production Neon database + Secrets Manager entries

**Files:** none (infra).

**Interfaces:**
- Consumes: the old owner-grade DSN in `workzenhr/platform-database-url` (never printed).
- Produces: DB `workzenhr_java`; secrets `workzenhr/java-db-url`, `java-db-username`, `java-db-password`, `custom-fields-encryption-key`, `java-redis-url`.

- [ ] **Step 1: Create the new database (old DB untouched)**

`tools.Neon.run_sql({ project_id: "cold-silence-26942574", sql: "CREATE DATABASE workzenhr_java" })`
Expected: `totalRowCount: 0`, no error. (For the secrets below, read the existing owner DSN into `$dsn` with the AWS CLI as in Task 3 Step 3.)

- [ ] **Step 2: Create the secrets from shell variables (never echo them)**

```powershell
$u = [uri]$dsn; $user = $u.UserInfo.Split(':')[0]; $pass = $u.UserInfo.Split(':')[1]
aws secretsmanager create-secret --name workzenhr/java-db-url --secret-string "jdbc:postgresql://$($u.Host)/workzenhr_java`?sslmode=require"
aws secretsmanager create-secret --name workzenhr/java-db-username --secret-string $user
aws secretsmanager create-secret --name workzenhr/java-db-password --secret-string $pass
$b = New-Object byte[] 32; [System.Security.Cryptography.RandomNumberGenerator]::Fill($b)
aws secretsmanager create-secret --name workzenhr/custom-fields-encryption-key --secret-string ([Convert]::ToBase64String($b))
```

- [ ] **Step 3: Derive the Redis URL on logical DB 1 (isolates the new scheduler from the old BullMQ worker)**

```powershell
$r = aws secretsmanager get-secret-value --secret-id workzenhr/redis-url --query SecretString --output text
$r2 = $r -replace '(/[0-9]+)?$', '/1'
if ($r2 -notmatch '/1$') { throw "redis url rewrite failed" }
aws secretsmanager create-secret --name workzenhr/java-redis-url --secret-string $r2
```

- [ ] **Step 4: Verify metadata only**

Run: `aws secretsmanager describe-secret --secret-id workzenhr/java-db-url --query Name`
Expected: `"workzenhr/java-db-url"` (no values printed).

---

### Task 5: Build and push the two images

**Files:** none.

**Interfaces:**
- Consumes: Tasks 1–2 code.
- Produces: `workzenhr/core:java-2026-12-14-1`, ECR repo `workzenhr/web`, `workzenhr/web:java-2026-12-14-1`.

- [ ] **Step 1: Build and push the backend image**

```powershell
$reg = "040356032709.dkr.ecr.ap-south-1.amazonaws.com"
aws ecr get-login-password --region ap-south-1 | docker login --username AWS --password-stdin $reg
docker build -t "$reg/workzenhr/core:java-2026-12-14-1" backend
docker push "$reg/workzenhr/core:java-2026-12-14-1"
```

- [ ] **Step 2: Create the web repo, build and push**

```powershell
aws ecr create-repository --repository-name workzenhr/web
docker build --build-arg NEXT_PUBLIC_BASE_DOMAIN=workzenhr.in -t "$reg/workzenhr/web:java-2026-12-14-1" frontend
docker push "$reg/workzenhr/web:java-2026-12-14-1"
```

- [ ] **Step 3: Verify both images exist**

Run: `aws ecr describe-images --repository-name workzenhr/core --image-ids imageTag=java-2026-12-14-1 --query "imageDetails[0].imageTags"; aws ecr describe-images --repository-name workzenhr/web --image-ids imageTag=java-2026-12-14-1 --query "imageDetails[0].imageTags"`
Expected: both print the tag.

---

### Task 6: Backend task definition + ECS deploy

**Files:** none.

**Interfaces:**
- Consumes: image from Task 5, secrets from Task 4.
- Produces: `workzenhr-core` revision N running Spring Boot on `:3001` with management `:8081`; TG `workzenhr-core-tg` health on `:8081/actuator/health/readiness`.

- [ ] **Step 1: Capture rollback facts**

```powershell
aws ecs describe-services --cluster workzenhr --services workzenhr-core --query "services[0].{taskDef:taskDefinition,net:networkConfiguration.awsvpcConfiguration}" --output json
$ecsSg = aws ecs describe-services --cluster workzenhr --services workzenhr-core --query "services[0].networkConfiguration.awsvpcConfiguration.securityGroups[0]" --output text
```
Record `workzenhr-core:48`, the subnets and `$ecsSg`.

- [ ] **Step 2: Allow ALB health checks to the management port**

```powershell
$albSg = aws elbv2 describe-load-balancers --names workzenhr-alb --query "LoadBalancers[0].SecurityGroups[0]" --output text
aws ec2 authorize-security-group-ingress --group-id $ecsSg --protocol tcp --port 8081 --source-group $albSg
```

- [ ] **Step 3: Register the new task definition**

```powershell
aws ecs describe-task-definition --task-definition workzenhr-core:48 --query taskDefinition --output json > core-taskdef-old.json
```

Copy it to `core-java-taskdef.json`, remove the read-only fields (`taskDefinitionArn`,
`revision`, `status`, `requiresAttributes`, `compatibilities`, `registeredAt`,
`registeredBy`, `deregisteredAt`) and keep `executionRoleArn`/`taskRoleArn` as-is.
Register it with:
- image `040356032709.dkr.ecr.ap-south-1.amazonaws.com/workzenhr/core:java-2026-12-14-1`
- `cpu 1024`, `memory 2048`
- environment: `SPRING_PROFILES_ACTIVE=prod`, `PORT=3001`, `MANAGEMENT_PORT=8081`, `WORKZENHR_TENANT_SUFFIX=workzenhr.in`, `WORKZENHR_TENANT_ADMIN_HOST=platform.workzenhr.in`, `STORAGE_DRIVER=s3`, `S3_BUCKET=workzenhr-storage-040356032709`, `S3_REGION=ap-south-1`
- secrets: `DB_URL`→`workzenhr/java-db-url`, `DB_USERNAME`→`workzenhr/java-db-username`, `DB_PASSWORD`→`workzenhr/java-db-password`, `SPRING_DATA_REDIS_URL`→`workzenhr/java-redis-url`, `WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY`→`workzenhr/custom-fields-encryption-key`
- healthCheck command: `["CMD-SHELL","wget -qO- http://127.0.0.1:8081/actuator/health/readiness >/dev/null 2>&1 || exit 1"]`
- keep awslogs group `/ecs/workzenhr-core`, port mapping 3001

```powershell
aws ecs register-task-definition --cli-input-json file://core-java-taskdef.json --query "taskDefinition.taskDefinitionArn"
```

- [ ] **Step 4: Point the target group health check at the management port**

```powershell
aws elbv2 modify-target-group --target-group-arn arn:aws:elasticloadbalancing:ap-south-1:040356032709:targetgroup/workzenhr-core-tg/d8ad33a101f50afc --health-check-port 8081 --health-check-path /actuator/health/readiness
```

- [ ] **Step 5: Deploy and wait**

```powershell
aws ecs update-service --cluster workzenhr --service workzenhr-core --task-definition <new-arn> --force-new-deployment
aws ecs wait services-stable --cluster workzenhr --services workzenhr-core
```
Expected: waiter returns after the new task is healthy. Circuit breaker auto-rolls-back on failure.

- [ ] **Step 6: Verify the app booted and migrated**

```powershell
aws logs tail /ecs/workzenhr-core --since 15m --format short
```
Expected: Flyway `Successfully applied 43 migrations`, `Started ...Application`, no `Could not resolve placeholder` errors. Then `curl https://api.workzenhr.in/api/v1/public/...` (any public endpoint) returns a JSON API response, not a 502.

- [ ] **Step 7: Rollback (only if Step 6 fails)**

```powershell
aws ecs update-service --cluster workzenhr --service workzenhr-core --task-definition workzenhr-core:48
aws elbv2 modify-target-group --target-group-arn <core-tg> --health-check-port 3001 --health-check-path /health
```

---

### Task 7: Frontend ECS service, target group, ALB rules and ACM certificate

**Files:** none.

**Interfaces:**
- Consumes: `workzenhr/web:java-2026-12-14-1`, existing ALB/listener/SGs/VPC.
- Produces: ECS service `workzenhr-web` on `:3000`; TG `workzenhr-web-tg`; ALB routing (default → web, `/api/*` → core, `/socket.io/*` → notify, host `api.workzenhr.in` → core); ACM cert for `workzenhr.in + *.workzenhr.in` attached to the 443 listener.

- [ ] **Step 1: Request the wildcard certificate and publish its DNS validation**

```powershell
$cert = aws acm request-certificate --domain-name workzenhr.in --subject-alternative-names "*.workzenhr.in" --validation-method DNS --query CertificateArn --output text
aws acm describe-certificate --certificate-arn $cert --query "Certificate.DomainValidationOptions[].[ResourceRecord.Name,ResourceRecord.Value]" --output json
```
Create the returned CNAME(s) in the Cloudflare zone with `tools.cloudflare.dns_records_create`, then:
`aws acm wait certificate-validated --certificate-arn $cert` → certificate `ISSUED`.

- [ ] **Step 2: Attach the certificate to the HTTPS listener (existing cert stays as default)**

```powershell
aws elbv2 add-listener-certificates --listener-arn arn:aws:elasticloadbalancing:ap-south-1:040356032709:listener/app/workzenhr-alb/3629de9304557534/36642da940d56d3c --certificates CertificateArn=$cert
```

- [ ] **Step 3: Create the web target group and allow port 3000 from the ALB**

```powershell
$vpc = aws elbv2 describe-load-balancers --names workzenhr-alb --query "LoadBalancers[0].VpcId" --output text
$webTg = aws elbv2 create-target-group --name workzenhr-web-tg --protocol HTTP --port 3000 --target-type ip --vpc-id $vpc --health-check-path / --health-check-protocol HTTP --matcher HttpCode=200 --query "TargetGroups[0].TargetGroupArn" --output text
aws ec2 authorize-security-group-ingress --group-id $ecsSg --protocol tcp --port 3000 --source-group $albSg
```

- [ ] **Step 4: Register the web task definition and create the service**

Task definition (`workzenhr-web` family): image `.../workzenhr/web:java-2026-12-14-1`, port 3000, env `NODE_ENV=production`, awslogs group `/ecs/workzenhr-web`, health check `["CMD-SHELL","node -e \"fetch('http://127.0.0.1:3000/').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))\""]`, and the same `executionRoleArn`/`taskRoleArn` as `workzenhr-core:48`.

```powershell
aws logs create-log-group --log-group-name /ecs/workzenhr-web
```

```powershell
aws ecs create-service --cluster workzenhr --service-name workzenhr-web --task-definition workzenhr-web:<N> --desired-count 1 --launch-type FARGATE --network-configuration "awsvpcConfiguration={subnets=[<subnet-a>,<subnet-b>],securityGroups=[$ecsSg],assignPublicIp=ENABLED}" --load-balancers "targetGroupArn=$webTg,containerName=web,containerPort=3000" --health-check-grace-period-seconds 60 --deployment-circuit-breaker enable=true,rollback=true
```

- [ ] **Step 5: Rewire the ALB**

```powershell
# /api/* -> core
aws elbv2 create-rule --listener-arn <listener> --priority 5 --conditions Field=path-pattern,Values="/api/*" --actions Type=forward,TargetGroupArn=<core-tg>
# api host root -> core
aws elbv2 create-rule --listener-arn <listener> --priority 15 --conditions Field=host-header,Values="api.workzenhr.in" --actions Type=forward,TargetGroupArn=<core-tg>
# default -> web
aws elbv2 modify-listener --listener-arn <listener> --default-actions Type=forward,TargetGroupArn=$webTg
```
(The existing `/socket.io/*` rule at priority 10 stays.)

- [ ] **Step 6: Verify through the ALB before DNS changes**

```powershell
$albDns = aws elbv2 describe-load-balancers --names workzenhr-alb --query "LoadBalancers[0].DNSName" --output text
curl.exe -k --resolve workzenhr.in:443:<alb-ip> https://workzenhr.in/ -o page.html -w "%{http_code}"
curl.exe -k --resolve platform.workzenhr.in:443:<alb-ip> https://platform.workzenhr.in/ -o platform.html -w "%{http_code}"
```
Expected: `200` for both, and `page.html` contains the WorkZenHR marketing shell. (Resolve the ALB IP with `nslookup $albDns`.)

---

### Task 8: Bootstrap the first platform SUPER_ADMIN

**Files:** none.

**Interfaces:**
- Consumes: DB `workzenhr_java` after Task 6's Flyway run; the `platform_user` table from `V1__baseline.sql`.
- Produces: one ACTIVE `SUPER_ADMIN` row for `aniketjha348@gmail.com`.

- [ ] **Step 1: Generate a strong temporary password and its BCrypt-12 hash**

```powershell
$chars = (48..57)+(65..90)+(97..122)
$pw = (-join (1..24 | ForEach-Object { [char]($chars | Get-Random) })) + "!Aa9"
$cryptoJar = (Get-ChildItem "$HOME\.m2\repository\org\springframework\security\spring-security-crypto" -Recurse -Filter "spring-security-crypto-*.jar" | Select-Object -First 1).FullName
$code = 'new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12).encode("' + $pw + '")'
$hash = (($code | jshell --class-path $cryptoJar 2>$null) | Select-String '\$2[aby]\$12\$').ToString().Trim()
if (-not $hash) { throw "hash generation failed" }
```
Expected: `$hash` starts with `$2a$12$`. Keep `$pw` only in the shell; tell the user once at the end.

- [ ] **Step 2: Insert the operator row**

`platform_user` columns (V1): `id, email, name, password_hash, role, status, must_change_password, created_at, updated_at`.
Call `tools.Neon.run_sql` with `project_id "cold-silence-26942574"`, `database_name "workzenhr_java"` and (substituting `$id = [guid]::NewGuid().ToString()` and `$hash`):

```sql
INSERT INTO platform_user (id, email, name, password_hash, role, status, must_change_password, created_at, updated_at)
VALUES ('<id>', 'aniketjha348@gmail.com', 'Aniket', '<hash>', 'SUPER_ADMIN', 'ACTIVE', true, now(), now())
```

- [ ] **Step 3: Verify the row**

`tools.Neon.run_sql({ project_id: "cold-silence-26942574", database_name: "workzenhr_java", sql: "SELECT email, role, status FROM platform_user" })`
Expected: one row `aniketjha348@gmail.com | SUPER_ADMIN | ACTIVE`.

- [ ] **Step 4: Verify login end-to-end**

`curl.exe -X POST https://api.workzenhr.in/api/v1/auth/platform-login -H "Content-Type: application/json" -d "{\"email\":\"aniketjha348@gmail.com\",\"password\":\"<temp>\"}"`
Expected: 200 with a session cookie. Change the password right after first login (the row is flagged `must_change_password`).

---

### Task 9: DNS cutover to the ALB

**Files:** none.

**Interfaces:**
- Consumes: Tasks 6–8 verified.
- Produces: apex, `www`, `platform`, `*.workzenhr.in` all proxied to the ALB; zone SSL mode Full (strict).

- [ ] **Step 1: Set the zone SSL mode to Full (strict)**

`tools.cloudflare.zones_settings_edit({ path: { zone_id: "5cb1ecd47c4babbf2e18ac9b5e76951f", setting_id: "ssl" }, body: { value: "strict" } })`
(confirm the exact argument shape with `search({ query: "zones_settings_edit", namespace: "cloudflare" })` at execution time).

- [ ] **Step 2: Repoint the records**

Get the record ids from `tools.cloudflare.dns_records_list({ path: { zone_id } })`, then for `workzenhr.in` and `*.workzenhr.in` call
`tools.cloudflare.dns_records_update({ path: { zone_id, dns_record_id }, body: { type: "CNAME", name, content: "workzenhr-alb-442469571.ap-south-1.elb.amazonaws.com", proxied: true } })`.
Leave `api` and `www` as they are.

- [ ] **Step 3: Verify each surface**

```powershell
curl.exe -s -o NUL -w "%{http_code}" https://workzenhr.in/
curl.exe -s -o NUL -w "%{http_code}" https://platform.workzenhr.in/
curl.exe -s -o NUL -w "%{http_code}" https://api.workzenhr.in/api/v1/public/health 2>$null
```
Expected: `200`/`308` for the pages, and a JSON API response for the API host. Then log in on the platform host in a browser.

- [ ] **Step 4: Watch for 30–60 minutes**

`aws logs tail /ecs/workzenhr-core /ecs/workzenhr-web --since 10m` and ALB 5xx in CloudWatch. Roll back per the design doc §10 on sustained 5xx.

---

### Task 10: Decommission the old runtime and write the cutover report

**Files:**
- Create: `docs/reports/AWS_CUTOVER_2026-12-14.md`

- [ ] **Step 1: Scale the old services down (task definitions kept)**

```powershell
aws ecs update-service --cluster workzenhr --service workzenhr-worker --desired-count 0
aws ecs update-service --cluster workzenhr --service workzenhr-notify --desired-count 0
```

- [ ] **Step 2: Keep rollback assets 3–7 days**

Pages project `workzen-web`, Neon old DB, `workzenhr-core:48`, old secrets, `/socket.io/*` rule.

- [ ] **Step 3: Write the report**

`docs/reports/AWS_CUTOVER_2026-12-14.md`: images/tags deployed, task-def ARNs, cert ARN, DNS changes, verification evidence (status codes, log lines), rollback commands, follow-ups (RLS role split, S3 driver hardening, GitHub repo sync, wildcard tenant verification, CI for the new stack).

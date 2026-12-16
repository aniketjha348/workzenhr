package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.application.DocumentStorageService;
import com.workzenhr.modules.documents.application.StoredObject;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * S3 implementation of {@link DocumentStorageService} (private bucket,
 * AES256 at rest, presigned downloads). Selected with
 * {@code STORAGE_DRIVER=s3}; credentials come from the default provider chain
 * (the ECS task role in production).
 */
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
            @Value("${workzenhr.documents.s3.bucket}") String bucket) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("S3_BUCKET must be set when STORAGE_DRIVER=s3");
        }
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    @Override
    public StoredObject put(String key, byte[] content, String contentType) {
        String safeKey = DocumentStorageService.assertSafeKey(key);
        if (content == null) {
            throw new BusinessException("Content is required to store an object.");
        }
        s3.putObject(PutObjectRequest.builder()
                .bucket(bucket)
                .key(safeKey)
                .contentType(contentType)
                .serverSideEncryption(ServerSideEncryption.AES256)
                .build(), RequestBody.fromBytes(content));
        return new StoredObject(safeKey, content, contentType, content.length);
    }

    @Override
    public StoredObject get(String key) {
        String safeKey = DocumentStorageService.assertSafeKey(key);
        try {
            ResponseBytes<GetObjectResponse> bytes = s3.getObjectAsBytes(
                    GetObjectRequest.builder().bucket(bucket).key(safeKey).build());
            byte[] content = bytes.asByteArray();
            return new StoredObject(safeKey, content, bytes.response().contentType(), content.length);
        } catch (NoSuchKeyException e) {
            throw new BusinessException("NOT_FOUND", 404, "Object not found: " + safeKey);
        }
    }

    @Override
    public void delete(String key) {
        String safeKey = DocumentStorageService.assertSafeKey(key);
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(safeKey).build());
        } catch (NoSuchKeyException ignored) {
            // Missing keys are not an error (TS local driver swallows ENOENT).
        }
    }

    @Override
    public String presignDownloadUrl(String key, int expiresInSeconds) {
        String safeKey = DocumentStorageService.assertSafeKey(key);
        return presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofSeconds(clampTtl(expiresInSeconds)))
                .getObjectRequest(b -> b.bucket(bucket).key(safeKey))
                .build()).url().toString();
    }

    /** Clamp the presign TTL to 60..3600s, defaulting to 300s (TS parity). */
    static int clampTtl(int seconds) {
        if (seconds <= 0) {
            return DEFAULT_PRESIGN_TTL_SECONDS;
        }
        return Math.max(MIN_PRESIGN_TTL_SECONDS, Math.min(MAX_PRESIGN_TTL_SECONDS, seconds));
    }
}

package com.workzenhr.modules.documents.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.application.StoredObject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

@ExtendWith(MockitoExtension.class)
class S3DocumentStorageServiceTest {

    @Mock S3Client s3;
    @Mock S3Presigner presigner;
    S3DocumentStorageService service;

    @BeforeEach
    void setUp() {
        service = new S3DocumentStorageService(s3, presigner, "test-bucket");
    }

    @Test
    void putStoresObjectAndReturnsMetadata() {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        StoredObject stored = service.put("t1/file.txt", content, "text/plain");
        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(req.capture(), any(RequestBody.class));
        assertThat(req.getValue().bucket()).isEqualTo("test-bucket");
        assertThat(req.getValue().key()).isEqualTo("t1/file.txt");
        assertThat(req.getValue().contentType()).isEqualTo("text/plain");
        assertThat(req.getValue().serverSideEncryption()).isEqualTo(ServerSideEncryption.AES256);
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
    void presignReturnsSignedUrl() throws Exception {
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
    void blankBucketFailsFast() {
        assertThatThrownBy(() -> new S3DocumentStorageService(s3, presigner, " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_BUCKET");
    }

    @Test
    void rejectsTraversalKeys() {
        for (String bad : new String[] {"../etc/passwd", "a/../b", "\\abs", "/abs"}) {
            assertThatThrownBy(() -> service.get(bad))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("INVALID_KEY"));
        }
    }
}

package com.workzenhr.modules.documents.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * Beans for the S3 storage driver. Credentials use the default provider
 * chain (ECS task role in production); nothing is hard-coded here.
 */
@Configuration
@ConditionalOnProperty(name = "workzenhr.documents.storage-driver", havingValue = "s3")
class S3DocumentStorageConfig {

    @Bean
    S3Client s3Client(@Value("${workzenhr.documents.s3.region}") String region) {
        return S3Client.builder().region(Region.of(region)).build();
    }

    @Bean
    S3Presigner s3Presigner(@Value("${workzenhr.documents.s3.region}") String region) {
        return S3Presigner.builder().region(Region.of(region)).build();
    }
}

package com.workzenhr.modules.auth.infrastructure;

import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Wires {@link TenantScopedTransactionManager} as the application's
 * {@code transactionManager}, replacing Boot's default JPA transaction
 * manager (which backs off when a user bean of this type exists).
 *
 * <p>Existing only when JPA + a datasource are present, so web-slice tests
 * without a database keep working. The manager applies the transaction-local
 * RLS binding described in {@code V2__tenant_rls.sql} at every transaction
 * start — the database, not application code, then enforces tenant isolation.
 */
@Configuration
public class RlsTransactionConfiguration {

    @Bean(name = "transactionManager")
    @Primary
    @ConditionalOnBean({EntityManagerFactory.class, DataSource.class})
    public PlatformTransactionManager transactionManager(
            EntityManagerFactory entityManagerFactory, DataSource dataSource) {
        TenantScopedTransactionManager manager = new TenantScopedTransactionManager(entityManagerFactory);
        manager.setDataSource(dataSource);
        return manager;
    }
}

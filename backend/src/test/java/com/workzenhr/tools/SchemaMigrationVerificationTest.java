package com.workzenhr.tools;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Entity;
import java.util.HashMap;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.tool.schema.spi.SchemaManagementToolCoordinator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Live-database proof for the schema baseline (DATABASE_DESIGN §9 step 4):
 * Flyway applies {@code db/migration} to an empty PostgreSQL database, then
 * Hibernate validates the migrated schema against every entity mapping — the
 * same {@code ddl-auto: validate} check the application runs at startup.
 *
 * <p>Opt-in, because it needs a disposable database:
 *
 * <pre>{@code
 * docker run -d --rm --name workzenhr-schema-verify \
 *   -e POSTGRES_PASSWORD=verify -e POSTGRES_DB=workzenhr -p 5544:5432 postgres:16-alpine
 *
 * export WORKZENHR_VERIFY_DB_URL=jdbc:postgresql://localhost:5544/workzenhr
 * export WORKZENHR_VERIFY_DB_USERNAME=postgres
 * export WORKZENHR_VERIFY_DB_PASSWORD=verify
 * JAVA_HOME=<jdk-25> ./mvnw test -Dtest=SchemaMigrationVerificationTest
 * }</pre>
 *
 * <p>Robust against a database another context test already migrated: the
 * assertions are "the schema is at the latest applied version, nothing is
 * pending, and Hibernate validates it" rather than "this call applied N
 * migrations". That keeps the proof intact while removing the order coupling
 * that made a full-suite run fail on a shared disposable database.
 *
 * <p>Ignored without {@code WORKZENHR_VERIFY_DB_URL}, so CI stays DB-free.
 */
@EnabledIfEnvironmentVariable(named = "WORKZENHR_VERIFY_DB_URL", matches = ".+")
class SchemaMigrationVerificationTest {

    @Test
    void flywayBaselineValidatesAgainstEntityMappings() {
        String url = System.getenv("WORKZENHR_VERIFY_DB_URL");
        String user = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_USERNAME", "postgres");
        String password = System.getenv().getOrDefault("WORKZENHR_VERIFY_DB_PASSWORD", "");

        Flyway flyway = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        flyway.migrate();
        var info = flyway.info();
        assertThat(info.applied()).isNotEmpty();
        assertThat(info.pending()).isEmpty();
        assertThat(info.current()).isNotNull();

        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.connection.url", url)
                .applySetting("hibernate.connection.username", user)
                .applySetting("hibernate.connection.password", password)
                .applySetting("hibernate.hbm2ddl.delimiter", ";")
                .build();
        try {
            MetadataSources sources = new MetadataSources(registry);
            entities().forEach(sources::addAnnotatedClass);
            Metadata metadata = sources.buildMetadata();

            Map<String, Object> settings = new HashMap<>();
            settings.put("jakarta.persistence.schema-generation.database.action", "validate");

            // Throws SchemaManagementException when a table/column is missing or
            // its type disagrees with the entity mapping.
            SchemaManagementToolCoordinator.process(metadata, registry, settings, null);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    private static java.util.Set<Class<?>> entities() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        var found = new java.util.TreeSet<Class<?>>((a, b) -> a.getName().compareTo(b.getName()));
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.workzenhr")) {
            try {
                found.add(Class.forName(candidate.getBeanClassName()));
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
        return found;
    }
}

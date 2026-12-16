package com.workzenhr.tools;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.tool.schema.spi.SchemaManagementToolCoordinator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Dev-only schema baseline tooling (DATABASE_DESIGN §9 step 3: generate/capture
 * a reviewed baseline from the entities; never auto-DDL in shared environments).
 *
 * <p>The export half writes Hibernate's PostgreSQL {@code create} DDL for every
 * {@code @Entity} under {@code com.workzenhr} to {@code target/generated-schema.sql}.
 * It runs offline — no database, no Spring context — so
 * {@code db/migration/V1__baseline.sql} can be regenerated and re-reviewed when
 * entities change:
 *
 * <pre>{@code
 * JAVA_HOME=<jdk-25> ./mvnw test -Dtest=SchemaBaselineTest
 * }</pre>
 *
 * <p>The guard half fails the build when an entity's table is missing from
 * the committed migrations — {@code ddl-auto: validate} would otherwise only
 * surface that on a machine with a migrated database. V1__baseline.sql is
 * frozen, so the check scans every migration file under db/migration
 * (V1 baseline + additive V2+ migrations such as V7 biometric tables).
 */
class SchemaBaselineTest {

    private static final String BASE_PACKAGE = "com.workzenhr";
    private static final Path MIGRATIONS_DIR = Path.of("src/main/resources/db/migration");

    @Test
    void exportsSchemaDdl() throws IOException {
        Path output = Path.of("target/generated-schema.sql");
        Files.createDirectories(output.getParent());
        Files.deleteIfExists(output);

        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.hbm2ddl.delimiter", ";")
                .applySetting("hibernate.format_sql", "true")
                .build();
        try {
            MetadataSources sources = new MetadataSources(registry);
            discoverEntities().forEach(sources::addAnnotatedClass);
            Metadata metadata = sources.buildMetadata();

            Map<String, Object> settings = new HashMap<>();
            settings.put("jakarta.persistence.schema-generation.scripts.action", "create");
            settings.put("jakarta.persistence.schema-generation.scripts.create-target",
                    output.toAbsolutePath().toString());
            settings.put("hibernate.hbm2ddl.delimiter", ";");
            settings.put("hibernate.format_sql", "true");
            settings.put("hibernate.hbm2ddl.halt_on_error", "true");

            SchemaManagementToolCoordinator.process(metadata, registry, settings, null);
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }

        String ddl = Files.readString(output);
        assertThat(ddl).containsIgnoringCase("create table");
        assertThat(ddl).doesNotContain("create table null");
    }

    @Test
    void baselineCoversEveryEntityTable() throws IOException {
        assertThat(MIGRATIONS_DIR).exists();
        StringBuilder combined = new StringBuilder();
        try (var stream = Files.list(MIGRATIONS_DIR)) {
            for (Path migration : stream.filter(p -> p.getFileName().toString().endsWith(".sql")).sorted().toList()) {
                combined.append(Files.readString(migration).toLowerCase(Locale.ROOT)).append('\n');
            }
        }
        String sql = combined.toString();
        List<String> missing = entityTables().stream()
                .filter(table -> !sql.contains("create table " + table + " ("))
                .toList();

        assertThat(missing)
                .as("entities without a create table statement in %s", MIGRATIONS_DIR)
                .isEmpty();
    }

    /** Every {@code @Entity}'s physical table name (explicit {@code @Table} or implicit snake_case). */
    static Set<String> entityTables() {
        Set<String> tables = new TreeSet<>();
        for (Class<?> entity : discoverEntities()) {
            Table table = entity.getAnnotation(Table.class);
            tables.add(table != null && !table.name().isBlank()
                    ? table.name().toLowerCase(Locale.ROOT)
                    : snakeCase(entity.getSimpleName()));
        }
        return tables;
    }

    private static Set<Class<?>> discoverEntities() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        Set<Class<?>> entities = new TreeSet<>((a, b) -> a.getName().compareTo(b.getName()));
        for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
            try {
                entities.add(Class.forName(candidate.getBeanClassName()));
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
        return entities;
    }

    private static String snakeCase(String simpleName) {
        return simpleName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}

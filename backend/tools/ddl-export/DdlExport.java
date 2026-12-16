import jakarta.persistence.Entity;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.tool.schema.internal.SchemaCreatorImpl;
import org.hibernate.tool.schema.internal.exec.GenerationTargetToScript;
import org.hibernate.tool.schema.internal.exec.ScriptTargetOutputToFile;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Offline DDL exporter: builds Hibernate {@link Metadata} from every
 * {@code @Entity} class found under the compiled classes directory and
 * writes the PostgreSQL "create" script (Flyway V1 baseline) to a file.
 *
 * <p>Hibernate 6 (Spring Boot 3.5 / Hibernate ORM 6.6) removed the old
 * Hibernate 5 {@code org.hibernate.tool.hbm2ddl.SchemaExport} class. Its
 * successor is {@link SchemaCreatorImpl} used together with
 * {@link GenerationTargetToScript} / {@link ScriptTargetOutputToFile}
 * ("script create output to file"), which is what this program uses.
 *
 * <p>Usage (see README.md in this folder):
 * <pre>
 *   java -cp tools/ddl-export/classes;&lt;dependency-classpath&gt;;target/classes \
 *        DdlExport [classesRoot] [outputFile]
 * </pre>
 * Defaults: {@code target/classes} and
 * {@code src/main/resources/db/migration/V1__baseline.sql}.
 * Paths are resolved relative to the current working directory
 * (run from {@code backend/}).
 *
 * <p>No database connection is opened: the dialect is pinned to
 * {@link PostgreSQLDialect} and every DDL statement is sent only to the
 * file generation target.
 */
public final class DdlExport {

    private DdlExport() {
    }

    public static void main(String[] args) throws Exception {
        Path classesRoot = args.length > 0 ? Path.of(args[0]) : Path.of("target/classes");
        Path output = args.length > 1
                ? Path.of(args[1])
                : Path.of("src/main/resources/db/migration/V1__baseline.sql");

        if (!Files.isDirectory(classesRoot)) {
            throw new IllegalStateException(
                    "Classes root not found: " + classesRoot.toAbsolutePath()
                            + " — run 'mvn compile' first (see README.md).");
        }

        List<Class<?>> entities = findEntityClasses(classesRoot);
        if (entities.isEmpty()) {
            throw new IllegalStateException("No @Entity classes found under " + classesRoot);
        }
        System.out.println("Found " + entities.size() + " @Entity classes:");
        entities.forEach(c -> System.out.println("  " + c.getName()));

        Map<String, Object> settings = new HashMap<>();
        settings.put(AvailableSettings.DIALECT, PostgreSQLDialect.class.getName());
        // Match the naming strategy Spring Boot applies at runtime, so the
        // generated script and `ddl-auto: validate` agree even for any
        // column that relies on implicit naming.
        settings.put(AvailableSettings.PHYSICAL_NAMING_STRATEGY,
                "org.springframework.boot.orm.jpa.hibernate.CamelCaseToUnderscoresNamingStrategy");

        ServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySettings(settings)
                .build();
        try {
            MetadataSources sources = new MetadataSources(registry);
            entities.forEach(sources::addAnnotatedClass);
            Metadata metadata = sources.buildMetadata();

            // Script-create to a scratch file (SchemaExport successor).
            Path scratch = output.toAbsolutePath().getParent()
                    .resolve(output.getFileName() + ".raw.tmp");
            Files.createDirectories(scratch.getParent());
            Files.deleteIfExists(scratch);

            SchemaCreatorImpl creator = new SchemaCreatorImpl(registry);
            creator.doCreation(metadata, false,
                    new GenerationTargetToScript(
                            new ScriptTargetOutputToFile(scratch.toFile(), StandardCharsets.UTF_8.name()),
                            ";"));

            String ddl = Files.readString(scratch, StandardCharsets.UTF_8).strip();
            Files.deleteIfExists(scratch);
            if (ddl.isEmpty()) {
                throw new IllegalStateException("SchemaCreator produced no DDL");
            }

            long createTables = ddl.lines()
                    .filter(l -> l.stripLeading().toLowerCase().startsWith("create table"))
                    .count();
            System.out.println("CREATE TABLE statements in generated script: " + createTables);
            if (createTables != entities.size()) {
                throw new IllegalStateException(
                        "CREATE TABLE count (" + createTables + ") != entity count (" + entities.size()
                                + ") — generation errors were logged above; refusing to write a partial baseline.");
            }

            StringBuilder out = new StringBuilder();
            out.append("-- WorkZenHR Flyway V1 baseline — GENERATED, DO NOT EDIT BY HAND.\n");
            out.append("-- Generated by backend/tools/ddl-export/DdlExport.java from the JPA entities\n");
            out.append("-- (Hibernate ORM 6.6 SchemaCreator, PostgreSQLDialect). Regenerate with the\n");
            out.append("-- commands in backend/tools/ddl-export/README.md; change entity annotations\n");
            out.append("-- if the mapping itself is wrong, then regenerate.\n");
            out.append("-- Entities: ").append(entities.size())
                    .append(", CREATE TABLE statements: ").append(createTables).append(".\n\n");
            out.append(ddl);
            if (!ddl.endsWith("\n")) {
                out.append("\n");
            }

            Files.writeString(output, out.toString(), StandardCharsets.UTF_8);
            System.out.println("Wrote " + output.toAbsolutePath() + " (" + Files.size(output) + " bytes)");
        } finally {
            registry.close();
        }
    }

    /** Scans {@code classesRoot} for .class files carrying {@code @Entity}. */
    static List<Class<?>> findEntityClasses(Path classesRoot) throws Exception {
        List<Class<?>> entities = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(classesRoot)) {
            List<Path> classFiles = walk
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".class"))
                    .filter(p -> !p.getFileName().toString().contains("$"))
                    .sorted(Comparator.comparing(Path::toString))
                    .collect(Collectors.toList());
            for (Path classFile : classFiles) {
                String relative = classesRoot.relativize(classFile).toString();
                String className = relative
                        .substring(0, relative.length() - ".class".length())
                        .replace(File.separatorChar, '.');
                // Only module domain entities are in scope; skip anything else
                // quietly (test classes, application classes, inner classes).
                if (!className.startsWith("com.workzenhr.modules.")) {
                    continue;
                }
                Class<?> clazz = Class.forName(className, false, DdlExport.class.getClassLoader());
                if (clazz.isAnnotationPresent(Entity.class)) {
                    entities.add(clazz);
                }
            }
        }
        entities.sort(Comparator.comparing(Class::getName));
        return entities;
    }
}

package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the real jdtls does with the Maven settings of {@code .vscode/settings.json} ({@link MavenSettings}), on a small
 * Maven project whose build holds two plugin executions that m2e can run: {@code maven-resources-plugin:resources},
 * which the plugin describes as to be run (it copies {@code marker.txt} to {@code target/classes}), and {@code
 * maven-antrun-plugin:run}, which nothing describes, so that jdtls ignores it unless it is told to run it (it writes
 * {@code target/antrun-marker.txt}). The executions are run by the build that follows the import, after the status
 * {@code ServiceReady}, so a run is told by the files appearing and never by a delay: what must not run is checked once
 * a file that must run has appeared. Not run by {@code check}: {@code ./gradlew jdtlsProbe}, with {@code GABIER_JDTLS}
 * set and a network, since the plugins are fetched from the repository of Maven.
 */
class JdtlsMavenReplayTest {

    private static final Duration TIMEOUT = Duration.ofMinutes(5);
    private static final Duration BUILD = Duration.ofMinutes(3);
    private static final String POM = """
        <project xmlns="http://maven.apache.org/POM/4.0.0">
          <modelVersion>4.0.0</modelVersion>
          <groupId>demo</groupId><artifactId>demo</artifactId><version>1</version>
          <properties><maven.compiler.release>21</maven.compiler.release><marker>antrun-marker.txt</marker></properties>
          <build><plugins><plugin>
            <groupId>org.apache.maven.plugins</groupId><artifactId>maven-antrun-plugin</artifactId><version>3.1.0</version>
            <executions><execution><phase>process-classes</phase><goals><goal>run</goal></goals>
              <configuration><target><touch file="${project.build.directory}/${marker}"/></target></configuration>
            </execution></executions>
          </plugin></plugins></build>
          %s
        </project>
        """;
    private static final String PROFILE_OF_M2E = """
        <profiles><profile><id>only-m2e</id>
          <activation><property><name>m2e.version</name></property></activation>
          <properties><marker>m2e-marker.txt</marker></properties>
        </profile></profiles>\
        """;
    private static final String MAPPING = """
        <lifecycleMappingMetadata><pluginExecutions>
          <pluginExecution>
            <pluginExecutionFilter><groupId>org.apache.maven.plugins</groupId><artifactId>maven-resources-plugin</artifactId>
              <versionRange>[0,)</versionRange><goals><goal>resources</goal></goals></pluginExecutionFilter>
            <action><ignore/></action>
          </pluginExecution>
          <pluginExecution>
            <pluginExecutionFilter><groupId>org.apache.maven.plugins</groupId><artifactId>maven-antrun-plugin</artifactId>
              <versionRange>[0,)</versionRange><goals><goal>run</goal></goals></pluginExecutionFilter>
            <action><execute/></action>
          </pluginExecution>
        </pluginExecutions></lifecycleMappingMetadata>
        """;

    @TempDir
    Path directory;

    private Path root;
    private Path cache;

    @BeforeEach
    void aMavenProject() throws IOException {
        root = Files.createDirectories(directory.resolve("project")).toRealPath();
        Files.createDirectories(root.resolve("src/main/java"));
        Files.createDirectories(root.resolve("src/main/resources"));
        Files.writeString(root.resolve("src/main/java/Main.java"), "class Main {}\n");
        Files.writeString(root.resolve("src/main/resources/marker.txt"), "copied\n");
        Files.writeString(root.resolve("pom.xml"), POM.formatted(""));
        Files.createDirectories(root.resolve("config/m2e"));
        Files.writeString(root.resolve("config/m2e/mapping.xml"), MAPPING);
        cache = Files.createDirectories(directory.resolve("cache"));
    }

    private void settings(String members) throws IOException {
        Files.createDirectories(root.resolve(".vscode"));
        Files.writeString(root.resolve(".vscode/settings.json"), "{" + members + "}");
    }

    private Path resourcesCopied() {
        return root.resolve("target/classes/marker.txt");
    }

    private Path antrunRan() {
        return root.resolve("target/antrun-marker.txt");
    }

    private void forgetTheBuild() throws IOException {
        try (Stream<Path> files = Files.walk(root.resolve("target"))) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    /** Starts jdtls on the kept workspace, waits for the file to appear, then lets {@code then} look at the project. */
    private void startAndWaitFor(Path file, Runnable then) throws Exception {
        var real = RealJdtls.launcher();
        var launcher = new JdtlsLauncher(real.launcher(), real.javaHome(), List.of(), Optional.of(cache));
        try (var session = JdtlsSession.start(
                launcher, JdtlsSettings.of(root, List.of(root), TIMEOUT), System.out::println, ignored -> {})) {
            long deadline = System.nanoTime() + BUILD.toNanos();
            while (!Files.exists(file) && System.nanoTime() < deadline) {
                Thread.sleep(500);
            }
            assertThat(file)
                    .as("the build of jdtls ran the execution that writes it")
                    .exists();
            then.run();
        }
    }

    @Test
    void theLifecycleMappingOfTheProjectKeepsAnExecutionFromRunningAndRunsTheOneItSaysToRun() throws Exception {
        startAndWaitFor(
                resourcesCopied(),
                () -> assertThat(antrunRan())
                        .as("no mapping: nothing runs antrun")
                        .doesNotExist());

        forgetTheBuild();
        settings("\"java.configuration.maven.lifecycleMappings\": \"config/m2e/mapping.xml\"");
        startAndWaitFor(
                antrunRan(),
                () -> assertThat(resourcesCopied())
                        .as("the mapping ignores what the plugin says to run")
                        .doesNotExist());

        forgetTheBuild();
        settings("");
        startAndWaitFor(
                resourcesCopied(),
                () -> assertThat(antrunRan()).as("the mapping is gone").doesNotExist());
    }

    @Test
    void theDefaultActionOfTheProjectRunsTheExecutionsNoPluginDescribes() throws Exception {
        settings("\"java.configuration.maven.defaultMojoExecutionAction\": \"execute\"");

        startAndWaitFor(antrunRan(), () -> assertThat(resourcesCopied()).exists());
    }

    @Test
    void theSettingsOfMavenOfTheProjectAreReadFromAPathAgainstItsFolder() throws Exception {
        Path repository = directory.resolve("repository");
        Files.writeString(
                root.resolve("maven-settings.xml"),
                "<settings><localRepository>" + repository + "</localRepository></settings>");
        settings("\"java.configuration.maven.userSettings\": \"maven-settings.xml\"");

        startAndWaitFor(
                resourcesCopied(),
                () -> assertThat(repository.resolve("org/apache/maven/plugins")).isDirectory());
    }

    @Test
    void aProfileOfThePomThatOnlyM2eActivatesAppliesToTheExecutionsOfTheImport() throws Exception {
        Files.writeString(root.resolve("pom.xml"), POM.formatted(PROFILE_OF_M2E));
        settings("\"java.configuration.maven.defaultMojoExecutionAction\": \"execute\"");

        startAndWaitFor(
                root.resolve("target/m2e-marker.txt"),
                () -> assertThat(antrunRan())
                        .as("the profile changed the file the execution writes")
                        .doesNotExist());
    }
}

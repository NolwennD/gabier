package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Maven settings of {@code .vscode/settings.json} that reach jdtls: the files of a folder, no jdtls. */
class MavenSettingsTest {

    @TempDir
    Path root;

    private void settings(String text) throws IOException {
        Files.createDirectories(root.resolve(".vscode"));
        Files.writeString(root.resolve(".vscode/settings.json"), text);
    }

    @Test
    void sendsNothingWhenTheProjectSaysNothing() throws IOException {
        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));

        settings("{\"java.completion.importOrder\": [\"#\", \"\"]}");

        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));
    }

    @Test
    void sendsTheActionAndTheSeverityJdtlsTakesForAPluginExecutionNoMappingCovers() throws IOException {
        settings("""
            {
              "java.configuration.maven.defaultMojoExecutionAction": "execute",
              "java.configuration.maven.notCoveredPluginExecutionSeverity": "ignore"
            }
            """);

        var maven = MavenSettings.read(root);

        assertThat(maven.values())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("defaultMojoExecutionAction", "execute", "notCoveredPluginExecutionSeverity", "ignore"));
        assertThat(maven.warnings()).isEmpty();
    }

    @Test
    void readsAFolderOfTheProjectAndAFolderOfTheMachineForTheFilesOfMaven() throws IOException {
        Path absolute = root.resolve("elsewhere/global.xml").toAbsolutePath();
        settings("""
            {
              // the mappings of the project, the settings of Maven of the user and of the machine
              "java.configuration.maven.lifecycleMappings": "config/m2e/mapping.xml",
              "java.configuration.maven.userSettings": "./settings.xml",
              "java.configuration.maven.globalSettings": "%s",
            }
            """.formatted(absolute));

        var maven = MavenSettings.read(root);

        assertThat(maven.values())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "lifecycleMappings",
                        root.resolve("config/m2e/mapping.xml").toString(),
                        "userSettings",
                        root.resolve("settings.xml").toString(),
                        "globalSettings",
                        absolute.toString()));
        assertThat(maven.warnings()).isEmpty();
    }

    @Test
    void leavesOutASettingThatIsNotTextAndSaysWhich() throws IOException {
        settings("""
            {
              "java.configuration.maven.userSettings": 12,
              "java.configuration.maven.defaultMojoExecutionAction": ["execute"],
              "java.configuration.maven.lifecycleMappings": "mapping.xml"
            }
            """);

        var maven = MavenSettings.read(root);

        assertThat(maven.values())
                .containsExactly(Map.entry(
                        "lifecycleMappings", root.resolve("mapping.xml").toString()));
        assertThat(maven.warnings())
                .containsExactly(
                        "ignored java.configuration.maven.defaultMojoExecutionAction of .vscode/settings.json: it is"
                                + " not text",
                        "ignored java.configuration.maven.userSettings of .vscode/settings.json: it is not text");
    }

    @Test
    void leavesOutASettingThatIsNotAPath() throws IOException {
        settings("{\"java.configuration.maven.userSettings\": \"a\\u0000b\"}");

        var maven = MavenSettings.read(root);

        assertThat(maven.values()).isEmpty();
        assertThat(maven.warnings())
                .containsExactly("ignored java.configuration.maven.userSettings of .vscode/settings.json: a\u0000b is"
                        + " not a path");
    }

    @Test
    void saysNothingOfAFileThatIsNotReadableAsSettings() throws IOException {
        settings("{\"java.configuration.maven.userSettings\": ");

        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));

        settings("[1, 2]");

        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));

        settings("null");

        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));

        Files.delete(root.resolve(".vscode/settings.json"));
        Files.createDirectory(root.resolve(".vscode/settings.json"));

        assertThat(MavenSettings.read(root)).isEqualTo(new MavenSettings(Map.of(), List.of()));
    }
}

package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;

class JdtlsSettingsTest {

    private static final Path ROOT = Path.of("/work/project");

    @Test
    void readsTheProcessTreeEveryQuarterOfASecondAndLetsJdtlsTenSecondsToShutDownByDefault() {
        var settings = JdtlsSettings.of(ROOT, List.of(), Duration.ofMinutes(10));

        assertThat(settings.projectRoot()).isEqualTo(ROOT);
        assertThat(settings.timeout()).isEqualTo(Duration.ofMinutes(10));
        assertThat(settings.treeInterval()).isEqualTo(Duration.ofMillis(250));
        assertThat(settings.shutdownTimeout()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void expectedProjectsAreTheAbsoluteNormalizedFoldersToCompareWithWhatJdtlsListed() {
        var settings =
                JdtlsSettings.of(ROOT, List.of(Path.of("/work/project/modules/../modules/a")), Duration.ofSeconds(1));

        assertThat(settings.expectedProjects()).containsExactly(Path.of("/work/project/modules/a"));
    }

    @Test
    void theListOfExpectedProjectsIsACopy() {
        var expected = new ArrayList<>(List.of(Path.of("/work/project/modules/a")));
        var settings = JdtlsSettings.of(ROOT, expected, Duration.ofSeconds(1));

        expected.add(Path.of("/work/project/modules/b"));

        assertThat(settings.expectedProjects()).containsExactly(Path.of("/work/project/modules/a"));
    }

    @Test
    void holdsThePreferencesJdtlsIsStartedWith() {
        // jdtls writes /** Name */ above the type of a file it creates with its default type comment, and an empty
        // setting means "the default": a type comment of white space only is judged empty when the template is
        // evaluated, so the type has none. (java.templates.fileHeader is empty by default: no header.)
        // A search for references answers the places of the symbol and no more: java.references.includeAccessors is
        // true by default, which adds the calls of the getter, the setter and the builder of a field to its
        // references, and java.references.includeDecompiledSources (true) is about class files, which gabier never
        // receives. Nothing about the imports order or thresholds: the project says them (JdtlsSettings.imports).
        assertThat(JdtlsSettings.javaPreferences())
                .isEqualTo(Map.of(
                        "java",
                        Map.of(
                                "completion",
                                Map.of("filteredTypes", List.of("com.sun.*", "sun.*", "jdk.*")),
                                "templates",
                                Map.of("typeComment", List.of(" ")),
                                "references",
                                Map.of("includeAccessors", false, "includeDecompiledSources", false))));
    }

    @Test
    void thePreferencesWithCleanUpsAreTheOnesJdtlsIsStartedWithPlusTheIdentifiersOfTheSettingJavaCleanupActions() {
        // java.cleanup.actions is what java/cleanup runs, in the order of the list (Eclipse JDT LS, SaveActionHandler).
        // The others are sent again: none must fall back to its default.
        var started =
                assertThat(JdtlsSettings.javaPreferences()).extractingByKey("java", as(InstanceOfAssertFactories.MAP));

        assertThat(JdtlsSettings.withCleanUps(List.of("stringConcatToTextBlock", "addOverride")))
                .extractingByKey("java", as(InstanceOfAssertFactories.MAP))
                .containsEntry("cleanup", Map.of("actions", List.of("stringConcatToTextBlock", "addOverride")))
                .containsKeys("completion", "templates", "references")
                .hasSize(4);
        started.hasSize(3).doesNotContainKey("cleanup");
    }

    @Test
    void thePreferencesWithoutCleanUpsSetTheSettingToAnEmptyList() {
        assertThat(JdtlsSettings.withCleanUps(List.of()))
                .extractingByKey("java", as(InstanceOfAssertFactories.MAP))
                .containsEntry("cleanup", Map.of("actions", List.of()));
    }

    @Test
    void thePreferencesAlsoDeclareTheJdksTheProjectChose() {
        var jdk = new JdtlsRuntimes.Jdk("JavaSE-25", Path.of("/jdk25"), "25.0.2");

        assertThat(JdtlsSettings.javaPreferences(List.of(jdk)))
                .extractingByKey("java", as(InstanceOfAssertFactories.MAP))
                .containsEntry("configuration", JdtlsRuntimes.configuration(List.of(jdk)))
                .containsKeys("completion", "templates", "references")
                .hasSize(4);
        assertThat(JdtlsSettings.javaPreferences(List.of())).isEqualTo(JdtlsSettings.javaPreferences());
    }

    @Test
    void thePreferencesAlsoGiveTheMavenSettingsOfTheProjectNextToTheJdks() {
        var jdk = new JdtlsRuntimes.Jdk("JavaSE-25", Path.of("/jdk25"), "25.0.2");
        var maven = new MavenSettings(Map.of("lifecycleMappings", "/project/mapping.xml"), List.of());

        assertThat(JdtlsSettings.javaPreferences(List.of(jdk), maven))
                .extractingByKey("java", as(InstanceOfAssertFactories.MAP))
                .containsEntry(
                        "configuration",
                        Map.of(
                                "runtimes",
                                JdtlsRuntimes.configuration(List.of(jdk)).get("runtimes"),
                                "maven",
                                Map.of("lifecycleMappings", "/project/mapping.xml")))
                .hasSize(4);
        assertThat(JdtlsSettings.javaPreferences(List.of(), maven))
                .extractingByKey("java", as(InstanceOfAssertFactories.MAP))
                .containsEntry("configuration", Map.of("maven", Map.of("lifecycleMappings", "/project/mapping.xml")));
        assertThat(JdtlsSettings.javaPreferences(List.of(), new MavenSettings(Map.of(), List.of())))
                .isEqualTo(JdtlsSettings.javaPreferences());
    }

    @Test
    void choosesTheJdksAsTheDaemonDoesUnlessTheTestGivesOtherSources() {
        var settings = JdtlsSettings.of(Path.of("/work/project"), List.of(), Duration.ofSeconds(1));
        var others = new RuntimeSources(List.of());

        assertThat(settings.runtimes()).isSameAs(RuntimeSources.STANDARD);
        assertThat(settings.choosing(others).runtimes()).isSameAs(others);
        assertThat(settings.choosing(others).projectRoot()).isEqualTo(settings.projectRoot());
    }
}

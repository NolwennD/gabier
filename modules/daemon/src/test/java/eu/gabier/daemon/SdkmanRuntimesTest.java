package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The source of the JDK named in {@code .sdkmanrc}: the files of a folder, no SDKMAN!, no jdtls, no real JDK. */
class SdkmanRuntimesTest {

    private static final RuntimeSource.Found NOTHING = new RuntimeSource.Found(List.of(), List.of());

    @TempDir
    Path root;

    @TempDir
    Path userHome;

    private Path installed(String identifier, String version) throws IOException {
        return installedIn(userHome.resolve(".sdkman/candidates"), identifier, version);
    }

    private static Path installedIn(Path candidates, String identifier, String version) throws IOException {
        Path home = Files.createDirectories(candidates.resolve("java").resolve(identifier));
        Files.writeString(home.resolve("release"), "JAVA_VERSION=\"" + version + "\"\n");

        return home;
    }

    private void sdkmanrc(String text) throws IOException {
        Files.writeString(root.resolve(".sdkmanrc"), text);
    }

    private RuntimeSource.Found read(Map<String, String> environment) {
        return new SdkmanRuntimes(environment, userHome).read(root);
    }

    private RuntimeSource.Found read() {
        return read(Map.of());
    }

    @Test
    void saysItIsTheFileOfTheProjectThatChoseAndThatItNamesTheJdkOfTheWholeProject() {
        var source = new SdkmanRuntimes(Map.of(), userHome);

        assertThat(source.description()).isEqualTo("chosen in .sdkmanrc");
        assertThat(source.namesOneJdkForTheProject()).isTrue();
    }

    @Test
    void choosesNothingWhenThereIsNoFileOrNoJavaInIt() throws IOException {
        assertThat(read()).isEqualTo(NOTHING);

        sdkmanrc("""
            # Enable auto-env through the sdkman_auto_env config
            gradle=9.1.0
            """);

        assertThat(read()).isEqualTo(NOTHING);
    }

    @Test
    void choosesTheCandidateTheFileNames() throws IOException {
        Path home = installed("25.0.2-tem", "25.0.2");
        installed("25.0.4-graal", "25.0.4");
        sdkmanrc("""
            # Enable auto-env through the sdkman_auto_env config
            # Add key=value pairs of SDKs to use below
            gradle=9.1.0
            java = 25.0.2-tem
            """);

        var found = read();

        assertThat(found.jdks()).containsExactly(new Jdk("JavaSE-25", home.toRealPath(), "25.0.2"));
        assertThat(found.warnings()).isEmpty();
    }

    @Test
    void looksInTheFolderSdkmanIsToldOf() throws IOException {
        Path candidates = installedIn(userHome.resolve("candidates"), "25.0.2-tem", "25.0.2");
        Path dir = installedIn(userHome.resolve("sdkman/candidates"), "25.0.2-tem", "25.0.4");
        sdkmanrc("java=25.0.2-tem\n");

        assertThat(read(Map.of(
                                "SDKMAN_CANDIDATES_DIR",
                                userHome.resolve("candidates").toString()))
                        .jdks())
                .extracting(Jdk::home)
                .containsExactly(candidates.toRealPath());
        assertThat(read(Map.of("SDKMAN_DIR", userHome.resolve("sdkman").toString()))
                        .jdks())
                .extracting(Jdk::home)
                .containsExactly(dir.toRealPath());
    }

    @Test
    void refusesACandidateThatIsNotInstalledAndSaysWhere() throws IOException {
        installed("21.0.1-open", "21.0.1");
        sdkmanrc("java=25.0.2-tem\n");

        var found = read();

        assertThat(found.jdks()).isEmpty();
        assertThat(found.warnings())
                .singleElement()
                .asString()
                .contains("25.0.2-tem")
                .contains(".sdkmanrc")
                .contains(userHome.resolve(".sdkman/candidates/java/25.0.2-tem").toString())
                .contains("no JDK");
    }

    @Test
    void refusesANameThatLeavesTheFolderOfTheCandidates() throws IOException {
        installed("25.0.2-tem", "25.0.2");
        for (String name : List.of("../java/25.0.2-tem", "a/b", "..")) {
            sdkmanrc("java=" + name + "\n");

            var found = read();

            assertThat(found.jdks()).as(name).isEmpty();
            assertThat(found.warnings()).as(name).singleElement().asString().contains("not the name of a JDK");
        }
    }

    @Test
    void saysWhenTheFileCannotBeRead() throws IOException {
        Files.createDirectories(root.resolve(".sdkmanrc"));

        assertThat(read().warnings()).singleElement().asString().contains("ignored .sdkmanrc");
    }
}

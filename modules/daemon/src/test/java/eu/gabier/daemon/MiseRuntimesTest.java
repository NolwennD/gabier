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

/** The source of the JDK named in {@code mise.toml}: the files of a folder, no mise, no jdtls, no real JDK. */
class MiseRuntimesTest {

    private static final RuntimeSource.Found NOTHING = new RuntimeSource.Found(List.of(), List.of());

    @TempDir
    Path root;

    @TempDir
    Path userHome;

    /** A JDK that mise installed as {@code name}, in the data folder it uses when nothing says another. */
    private Path installed(String name, String version) throws IOException {
        return installedIn(userHome.resolve(".local/share/mise"), name, version);
    }

    private static Path installedIn(Path data, String name, String version) throws IOException {
        Path home = Files.createDirectories(data.resolve("installs/java").resolve(name));
        Files.writeString(home.resolve("release"), "JAVA_VERSION=\"" + version + "\"\n");

        return home;
    }

    private void miseToml(String text) throws IOException {
        Files.writeString(root.resolve("mise.toml"), text);
    }

    private RuntimeSource.Found read(Map<String, String> environment) {
        return new MiseRuntimes(environment, userHome).read(root);
    }

    private RuntimeSource.Found read() {
        return read(Map.of());
    }

    @Test
    void saysItIsTheFileOfTheProjectThatChoseAndThatItNamesTheJdkOfTheWholeProject() {
        var source = new MiseRuntimes(Map.of(), userHome);

        assertThat(source.description()).isEqualTo("chosen in mise.toml");
        assertThat(source.namesOneJdkForTheProject()).isTrue();
    }

    @Test
    void choosesNothingWhenThereIsNoFileOrNoJavaInIt() throws IOException {
        assertThat(read()).isEqualTo(NOTHING);

        miseToml("""
            [tools]
            hk = "2.9.0"

            [tools."github:openjavaformat/open-java-format"]
            version = "2.98.0.6"

            [vars]
            java = "temurin-25"
            """);

        assertThat(read()).isEqualTo(NOTHING);
    }

    @Test
    void choosesTheJdkThatMiseInstalledUnderTheNameTheFileGives() throws IOException {
        Path home = installed("temurin-25", "25.0.2");
        installed("temurin-21", "21.0.1");
        miseToml("""
            [tools]
            java = "temurin-25"
            """);

        var found = read();

        assertThat(found.jdks()).containsExactly(new Jdk("JavaSE-25", home.toRealPath(), "25.0.2"));
        assertThat(found.warnings()).isEmpty();
    }

    @Test
    void choosesTheFolderASymbolicNameLeadsToAndGivesItsRealPlace() throws IOException {
        Path home = installed("temurin-25.0.2+10", "25.0.2");
        Files.createSymbolicLink(home.resolveSibling("temurin-25"), Path.of("temurin-25.0.2+10"));
        miseToml("[tools]\njava = 'temurin-25'\n");

        assertThat(read().jdks()).extracting(Jdk::home).containsExactly(home.toRealPath());
    }

    @Test
    void readsTheOtherFormsMiseAllows() throws IOException {
        Path home = installed("temurin-25", "25.0.2");
        for (String text : List.of(
                "[tools]\njava = [\"temurin-25\", \"temurin-17\"]\n",
                "[tools]\njava = [\n  \"temurin-25\",\n]\n",
                "[tools]\njava = { version = \"temurin-25\", postinstall = \"x\" } # the JDK\n",
                "[tools]\n\"java\" = \"temurin-25\"\n",
                "[tools.java]\nversion = \"temurin-25\"\n",
                "# the tools\n[tools]\nhk = \"2.9.0\"\njava = \"temurin-25\" # the JDK\n[vars]\nx = \"y\"\n")) {
            miseToml(text);

            assertThat(read().jdks()).as(text).extracting(Jdk::home).containsExactly(home.toRealPath());
        }
    }

    @Test
    void looksInTheDataFolderMiseIsToldOf() throws IOException {
        Path data = userHome.resolve("elsewhere");
        Path home = installedIn(data, "temurin-25", "25.0.2");
        Path xdg = installedIn(userHome.resolve("xdg/mise"), "temurin-25", "25.0.4");
        miseToml("[tools]\njava = \"temurin-25\"\n");

        assertThat(read(Map.of("MISE_DATA_DIR", data.toString())).jdks())
                .extracting(Jdk::home)
                .containsExactly(home.toRealPath());
        assertThat(read(Map.of("XDG_DATA_HOME", userHome.resolve("xdg").toString()))
                        .jdks())
                .extracting(Jdk::home)
                .containsExactly(xdg.toRealPath());
        assertThat(read(Map.of(
                                "MISE_DATA_DIR",
                                data.toString(),
                                "XDG_DATA_HOME",
                                userHome.resolve("xdg").toString()))
                        .jdks())
                .extracting(Jdk::home)
                .containsExactly(home.toRealPath());
    }

    @Test
    void refusesAJdkMiseDidNotInstallAndSaysWhere() throws IOException {
        installed("temurin-21", "21.0.1");
        miseToml("[tools]\njava = \"temurin-25\"\n");

        var found = read();

        assertThat(found.jdks()).isEmpty();
        assertThat(found.warnings())
                .singleElement()
                .asString()
                .contains("temurin-25")
                .contains("mise.toml")
                .contains(userHome.resolve(".local/share/mise/installs/java/temurin-25")
                        .toString())
                .contains("no JDK");
    }

    @Test
    void refusesANameThatLeavesTheFolderOfTheInstalls() throws IOException {
        installed("temurin-25", "25.0.2");
        for (String name : List.of("../java/temurin-25", "a/b", "a\\\\b", "..", ".", "")) {
            miseToml("[tools]\njava = \"" + name + "\"\n");

            var found = read();

            assertThat(found.jdks()).as(name).isEmpty();
            assertThat(found.warnings()).as(name).singleElement().asString().contains("not the name of a JDK");
        }
    }

    @Test
    void choosesTheJdkWhateverItsVersionIsAndLeavesTheComparisonWithTheProjectToTheStatus() throws IOException {
        installed("temurin-27", "27.0.1");
        miseToml("[tools]\njava = \"temurin-27\"\n");

        assertThat(read().jdks()).extracting(Jdk::name).containsExactly("JavaSE-27");
    }

    @Test
    void saysWhenTheFileCannotBeRead() throws IOException {
        Files.createDirectories(root.resolve("mise.toml"));

        assertThat(read().warnings()).singleElement().asString().contains("ignored mise.toml");
    }
}

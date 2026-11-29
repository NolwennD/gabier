package eu.gabier.daemon;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The JDK a tool of the machine installed under a name, for the sources that read a name in a file of the project
 * ({@link MiseRuntimes}, {@link SdkmanRuntimes}): the tool puts each JDK it installs in a folder of that name, in a
 * folder of its own that it documents, so the name is looked up there and no tool is run.
 */
final class InstalledJdks {

    private InstalledJdks() {}

    /**
     * The JDK in the folder {@code name} of {@code installs}, at its real place (a name that is a link, such as mise
     * makes for {@code temurin-25}, leads to the folder of the version it stands for), or nothing and a warning that
     * says why: the name is not the name of a folder, or no JDK is there.
     *
     * @param installs the folder where the tool puts its JDKs
     * @param name the name the file of the project gives
     * @param setting what the file says, for the warning ({@code java = "temurin-25" of mise.toml})
     * @param warnings where the warning goes
     */
    static Optional<Jdk> named(Path installs, String name, String setting, List<String> warnings) {
        if (isNotTheNameOfAFolder(name)) {
            warnings.add("ignored %s: %s is not the name of a JDK".formatted(setting, name));

            return Optional.empty();
        }
        Path folder = installs.resolve(name);
        Optional<Jdk> jdk = realPlaceOf(folder).flatMap(Jdk::at);
        if (jdk.isEmpty()) {
            warnings.add("ignored %s: there is no JDK at %s (no readable file release naming its version)"
                    .formatted(setting, folder));
        }

        return jdk;
    }

    private static boolean isNotTheNameOfAFolder(String name) {
        return name.isBlank() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\");
    }

    private static Optional<Path> realPlaceOf(Path folder) {
        try {
            return Optional.of(folder.toRealPath());
        } catch (IOException | InvalidPathException notThere) {
            return Optional.empty();
        }
    }
}

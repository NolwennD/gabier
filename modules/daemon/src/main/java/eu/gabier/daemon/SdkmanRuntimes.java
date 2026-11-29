package eu.gabier.daemon;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The JDK the project names in {@code .sdkmanrc}, the file of SDKMAN! (a line {@code java=25.0.2-tem}): a way of
 * choosing the JDK of an execution environment ({@link RuntimeSource}). The name is the folder of that name in the
 * candidates of SDKMAN! ({@code $SDKMAN_CANDIDATES_DIR}, else {@code $SDKMAN_DIR/candidates}, else
 * {@code ~/.sdkman/candidates}, then {@code java}), where SDKMAN! installs it; SDKMAN! itself is not run, and need not be
 * on the path of the daemon. The environment is the one the JDK is of ({@link Jdk#at}).
 */
final class SdkmanRuntimes implements RuntimeSource {

    static final String FILE = ".sdkmanrc";

    private final Map<String, String> environment;
    private final Path userHome;

    /**
     * Reads the variables and the home of the user it is given.
     *
     * @param environment the variables of the daemon
     * @param userHome the home of the user, where SDKMAN! installs by default
     */
    SdkmanRuntimes(Map<String, String> environment, Path userHome) {
        this.environment = Map.copyOf(environment);
        this.userHome = userHome;
    }

    @Override
    public String description() {
        return "chosen in " + FILE;
    }

    @Override
    public boolean namesOneJdkForTheProject() {
        return true;
    }

    /** Reads the file of the project; a file that is not there, or that names no {@code java}, chooses none. */
    @Override
    public Found read(Path root) {
        Path file = root.resolve(FILE);
        if (!Files.exists(file)) {
            return new Found(List.of(), List.of());
        }
        var warnings = new ArrayList<String>();
        String text;
        try {
            text = Files.readString(file);
        } catch (IOException e) {
            warnings.add("ignored %s: %s".formatted(FILE, e.getMessage()));

            return new Found(List.of(), warnings);
        }
        var jdks = new ArrayList<Jdk>();
        javaIn(text)
                .flatMap(name -> InstalledJdks.named(installs(), name, "java=%s of %s".formatted(name, FILE), warnings))
                .ifPresent(jdks::add);

        return new Found(jdks, warnings);
    }

    /** The name after {@code java=} in the lines of the file that are not comments. */
    private static Optional<String> javaIn(String text) {
        return text.lines()
                .map(String::strip)
                .filter(line -> line.startsWith("java"))
                .filter(line -> line.substring("java".length()).stripLeading().startsWith("="))
                .map(line -> line.substring(line.indexOf('=') + 1).strip())
                .findFirst();
    }

    private Path installs() {
        String candidates = environment.get("SDKMAN_CANDIDATES_DIR");
        if (candidates != null) {
            return Path.of(candidates).resolve("java");
        }
        String sdkman = environment.get("SDKMAN_DIR");

        return (sdkman != null ? Path.of(sdkman) : userHome.resolve(".sdkman")).resolve("candidates/java");
    }
}

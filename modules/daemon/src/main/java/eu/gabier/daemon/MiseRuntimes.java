package eu.gabier.daemon;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The JDK the project names in {@code mise.toml}, the file of mise (the tool {@code java} of {@code [tools]}:
 * {@code java = "temurin-25"}, a list of names (the first), {@code { version = "temurin-25" }} or the table
 * {@code [tools.java]}): a way of choosing the JDK of an execution environment ({@link RuntimeSource}). The name is the
 * folder of that name in the installs of mise ({@code $MISE_DATA_DIR}, else {@code $XDG_DATA_HOME/mise}, else
 * {@code ~/.local/share/mise}, then {@code installs/java}), where mise installs it and makes a link of each shorter name
 * ({@code temurin-25}, {@code 25}, {@code latest}); mise itself is not run, and need not be on the path of the daemon.
 * The environment is the one the JDK is of ({@link Jdk#at}).
 */
final class MiseRuntimes implements RuntimeSource {

    static final String FILE = "mise.toml";

    private static final Pattern TABLE = Pattern.compile("(?m)^[ \\t]*\\[([^\\[\\]\\r\\n]*)\\]");
    private static final Pattern JAVA_OF_TOOLS =
            Pattern.compile("(?m)^[ \\t]*\"?java\"?[ \\t]*=\\s*(?:\\[\\s*|\\{[^}]*?\\bversion[ \\t]*=["
                    + " \\t]*)?([\"'])([^\"'\\r\\n]*)\\1");
    private static final Pattern VERSION_OF_JAVA =
            Pattern.compile("(?m)^[ \\t]*version[ \\t]*=[ \\t]*([\"'])([^\"'\\r\\n]*)\\1");

    private final Map<String, String> environment;
    private final Path userHome;

    /**
     * Reads the variables and the home of the user it is given.
     *
     * @param environment the variables of the daemon
     * @param userHome the home of the user, where mise installs by default
     */
    MiseRuntimes(Map<String, String> environment, Path userHome) {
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
                .flatMap(name ->
                        InstalledJdks.named(installs(), name, "java = \"%s\" of %s".formatted(name, FILE), warnings))
                .ifPresent(jdks::add);

        return new Found(jdks, warnings);
    }

    /** The name of the JDK in the text of the file: in {@code [tools]} or, failing that, in {@code [tools.java]}. */
    private static Optional<String> javaIn(String text) {
        return firstQuoted(JAVA_OF_TOOLS, bodyOf("tools", text))
                .or(() -> firstQuoted(VERSION_OF_JAVA, bodyOf("tools.java", text)));
    }

    private static Optional<String> firstQuoted(Pattern pattern, String body) {
        var found = pattern.matcher(body);

        return found.find() ? Optional.of(found.group(2)) : Optional.empty();
    }

    /** What the file says in a table, up to the next one ({@code ""} for a table that is not there). */
    private static String bodyOf(String table, String text) {
        var headers = TABLE.matcher(text);
        var body = new StringBuilder();
        boolean inTable = false;
        int from = 0;
        while (headers.find()) {
            if (inTable) {
                body.append(text, from, headers.start());
            }
            inTable = headers.group(1).strip().equals(table);
            from = headers.end();
        }
        if (inTable) {
            body.append(text, from, text.length());
        }

        return body.toString();
    }

    private Path installs() {
        String data = environment.get("MISE_DATA_DIR");
        String xdg = environment.get("XDG_DATA_HOME");
        Path mise = data != null
                ? Path.of(data)
                : xdg != null ? Path.of(xdg).resolve("mise") : userHome.resolve(".local/share/mise");

        return mise.resolve("installs/java");
    }
}

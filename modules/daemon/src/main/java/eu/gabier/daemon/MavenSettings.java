package eu.gabier.daemon;

import eu.gabier.protocol.Json;
import eu.gabier.protocol.MalformedJsonException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What the project says of the way jdtls takes in its Maven build, read from the settings {@code
 * java.configuration.maven.*} of {@code .vscode/settings.json} (the file the imports and the JDKs already come from) and
 * given to jdtls as they are, in its initialization options: the lifecycle mappings (which goals of a plugin m2e
 * runs, and which it ignores), what it does with a plugin execution that no mapping covers, how it says so, and the
 * files of settings of Maven. They are the settings of the Eclipse JDT LS ({@code Preferences}); the daemon adds no
 * setting of its own, and checks none of them: what jdtls does with a value it does not understand is its answer. A
 * setting that is not text cannot be given, and is left out with a warning; the other files of the project are not
 * read.
 *
 * <p>A path that is not absolute is read against the folder of the project, as the paths of the other files of the
 * project are, so one committed file serves every machine. The file is read each time jdtls starts: a change counts at
 * the next start of the daemon.
 *
 * @param values the settings given to jdtls, each by its name under {@code java.configuration.maven}
 * @param warnings what is wrong with the settings, in English, one line each
 */
record MavenSettings(Map<String, String> values, List<String> warnings) {

    private static final String PREFIX = "java.configuration.maven.";
    private static final String FILE = ImportPreferences.VSCODE_FILE;

    /** The settings, in the order the page names them, with the ones that name a file apart. */
    private static final List<String> NAMES = List.of(
            "lifecycleMappings",
            "defaultMojoExecutionAction",
            "notCoveredPluginExecutionSeverity",
            "userSettings",
            "globalSettings");

    private static final Set<String> FILES = Set.of("lifecycleMappings", "userSettings", "globalSettings");

    MavenSettings {
        values = Map.copyOf(values);
        warnings = List.copyOf(warnings);
    }

    /** Reads the file of the project; a file that is not there, or that does not set them, gives nothing. */
    static MavenSettings read(Path root) {
        var values = new LinkedHashMap<String, String>();
        var warnings = new ArrayList<String>();
        Optional<Map<?, ?>> settings = settings(root.resolve(FILE));
        for (String name : NAMES) {
            settings.filter(found -> found.containsKey(PREFIX + name))
                    .ifPresent(found -> setting(root, name, found.get(PREFIX + name), values, warnings));
        }

        return new MavenSettings(values, warnings);
    }

    private static void setting(
            Path root, String name, @Nullable Object value, Map<String, String> values, List<String> warnings) {
        if (!(value instanceof String text)) {
            warnings.add("ignored %s%s of %s: it is not text".formatted(PREFIX, name, FILE));

            return;
        }
        if (!FILES.contains(name)) {
            values.put(name, text);

            return;
        }
        try {
            values.put(name, root.resolve(text).normalize().toString());
        } catch (InvalidPathException notAPath) {
            warnings.add("ignored %s%s of %s: %s is not a path".formatted(PREFIX, name, FILE, text));
        }
    }

    /**
     * The settings of the file, none when it is not there or is not readable as settings: {@link VsCodeRuntimes} says
     * so in its own warnings, which {@code status} shows, so this does not say it twice.
     */
    private static Optional<Map<?, ?>> settings(Path file) {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(Json.parse(JsonWithComments.clean(Files.readString(file))))
                    .filter(Map.class::isInstance)
                    .map(Map.class::cast);
        } catch (IOException | MalformedJsonException unreadable) {
            return Optional.empty();
        }
    }
}

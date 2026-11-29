package eu.gabier.daemon;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The ways the daemon knows to choose the JDK of an execution environment, in their order of precedence: the one place
 * that lists them. For an environment the first source that chooses a JDK wins, and a later one is not heard of for it;
 * what every source found wrong is told, and so is a JDK that two sources choose differently for one environment. Adding a way is a class that implements {@link RuntimeSource} and a line in
 * {@link #STANDARD}; removing one is deleting that line (and its class).
 *
 * @param ordered the sources, the first having the precedence
 */
record RuntimeSources(List<RuntimeSource> ordered) {

    /** The sources of the daemon, the first having the precedence. */
    static final RuntimeSources STANDARD = new RuntimeSources(List.of(
            new VsCodeRuntimes(),
            new MiseRuntimes(System.getenv(), Path.of(System.getProperty("user.home"))),
            new SdkmanRuntimes(System.getenv(), Path.of(System.getProperty("user.home")))));

    RuntimeSources {
        ordered = List.copyOf(ordered);
    }

    /** What the sources choose for the project at {@code root}, one JDK for each environment, and what they warn of. */
    Chosen read(Path root) {
        Map<String, Choice> byEnvironment = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (RuntimeSource source : ordered) {
            RuntimeSource.Found found = source.read(root);
            warnings.addAll(found.warnings());
            for (Jdk jdk : found.jdks()) {
                var choice = new Choice(jdk, source.description(), source.namesOneJdkForTheProject());
                Choice first = byEnvironment.putIfAbsent(jdk.name(), choice);
                if (first != null && !isSameFolder(first.jdk().home(), jdk.home())) {
                    warnings.add("%s is chosen by two sources that disagree: %s (%s), %s (%s); the first is used"
                            .formatted(jdk.name(), first.source(), first.jdk().home(), choice.source(), jdk.home()));
                }
            }
        }

        return new Chosen(List.copyOf(byEnvironment.values()), warnings);
    }

    private static boolean isSameFolder(Path first, Path second) {
        try {
            return Files.isSameFile(first, second);
        } catch (IOException notThere) {
            return first.equals(second);
        }
    }

    /**
     * A JDK that a source chose.
     *
     * @param jdk the JDK
     * @param source how that source says it ({@link RuntimeSource#description})
     * @param ofTheWholeProject whether that source names one JDK for the whole project
     *     ({@link RuntimeSource#namesOneJdkForTheProject})
     */
    record Choice(Jdk jdk, String source, boolean ofTheWholeProject) {}

    /**
     * What the sources chose.
     *
     * @param choices the JDK of each environment that a source chose
     * @param warnings what the sources found wrong, in English, one line each
     */
    record Chosen(List<Choice> choices, List<String> warnings) {

        Chosen {
            choices = List.copyOf(choices);
            warnings = List.copyOf(warnings);
        }

        /** The JDKs chosen, one for each environment. */
        List<Jdk> jdks() {
            return choices.stream().map(Choice::jdk).toList();
        }
    }
}

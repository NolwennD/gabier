package eu.gabier.daemon;

import eu.gabier.daemon.JdtlsRuntimes.Jdk;
import eu.gabier.protocol.ImportSettings;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a jdtls session is asked to do and how long it may take.
 *
 * @param projectRoot the folder jdtls is initialized on
 * @param expectedProjects the folders of the projects jdtls must have imported when it says it is ready (absolute and
 *     normalized, whatever they were given as); none when the project is served whatever jdtls finds in it
 * @param timeout how long the whole start may take, all its waits together, and then each request to the started jdtls
 * @param treeInterval how long to wait between two readings of the process tree of jdtls
 * @param shutdownTimeout how long jdtls is given to answer the shutdown and to exit, and then each process of its tree
 *     to end once killed
 * @param workspace where jdtls keeps its workspace, and what becomes of it
 * @param runtimes the ways of choosing the JDK of an execution environment, in their order of precedence
 */
record JdtlsSettings(
        Path projectRoot,
        List<Path> expectedProjects,
        Duration timeout,
        Duration treeInterval,
        Duration shutdownTimeout,
        JdtlsWorkspace workspace,
        RuntimeSources runtimes) {

    private static final Duration TREE_INTERVAL = Duration.ofMillis(250);
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);
    private static final List<String> FILTERED_TYPES = List.of("com.sun.*", "sun.*", "jdk.*");

    JdtlsSettings {
        expectedProjects = expectedProjects.stream()
                .map(project -> project.toAbsolutePath().normalize())
                .toList();
    }

    /** The settings that choose the JDKs as the daemon does ({@link RuntimeSources#STANDARD}). */
    JdtlsSettings(
            Path projectRoot,
            List<Path> expectedProjects,
            Duration timeout,
            Duration treeInterval,
            Duration shutdownTimeout,
            JdtlsWorkspace workspace) {
        this(projectRoot, expectedProjects, timeout, treeInterval, shutdownTimeout, workspace, RuntimeSources.STANDARD);
    }

    /** The same settings, with these ways of choosing the JDKs: for a test of what a session does with a choice. */
    JdtlsSettings choosing(RuntimeSources sources) {
        return new JdtlsSettings(
                projectRoot, expectedProjects, timeout, treeInterval, shutdownTimeout, workspace, sources);
    }

    static JdtlsSettings of(Path projectRoot, List<Path> expectedProjects, Duration timeout) {
        return new JdtlsSettings(
                projectRoot, expectedProjects, timeout, TREE_INTERVAL, SHUTDOWN_TIMEOUT, JdtlsWorkspace.temporary());
    }

    /**
     * The {@code java.*} preferences jdtls is initialized with ({@code initializationOptions.settings}, in the nested
     * form of the JSON settings). They are the ones that decide what jdtls writes (Eclipse JDT LS, {@code Preferences};
     * the descriptions are those of the {@code vscode-java} settings). The ones that decide what the organization of
     * the imports writes are not among them: gabier has none of its own, it follows the project ({@link #imports}).
     *
     * <ul>
     *   <li>{@code java.completion.filteredTypes}: the types jdtls never offers, where the organization of the imports
     *       looks for the type a name stands for: a type of a package that matches is not a candidate. The default
     *       (Eclipse JDT LS, {@code Preferences.JAVA_COMPLETION_FILTERED_TYPES_DEFAULT}: {@code com.sun.*}, {@code
     *       io.micrometer.shaded.*}, {@code java.awt.*}, {@code jdk.*}, {@code org.graalvm.*}, {@code sun.*}) is held
     *       by jdtls only when the client sends the setting: without it, {@code Pattern} has two candidates, {@code
     *       java.util.regex.Pattern} and {@code com.sun.org.apache.xalan.internal.xsltc.compiler.Pattern}, and the
     *       organization asks the client to choose. It is the classes of the JDK that are not meant to be used
     *       ({@code com.sun.*}, {@code sun.*}, {@code jdk.*}); {@code java.awt.*}, which is public, is not filtered, so
     *       that {@code List} stays a real choice between {@code java.util.List} and {@code java.awt.List};
     *   <li>{@code java.templates.typeComment}: the Javadoc jdtls writes above the type of a file it creates (the
     *       snippets of {@code SnippetCompletionProposal} use it). By default it is a Javadoc with the name of the
     *       type, and an empty setting means that default. A comment of white space only, which the evaluation of the template
     *       judges empty ({@code StubUtility.evaluateTemplate}), gives a type with no comment. There is no file header
     *       to turn off: {@code java.templates.fileHeader} is empty by default. {@code
     *       java.codeGeneration.generateComments} is {@code false} by default, and does not govern these snippets;
     *   <li>{@code java.references.includeAccessors}: with the default ({@code true}) a search for the references of a
     *       field also gives the calls of its getter, its setter and its builder ({@code ReferencesHandler}), which are
     *       uses of other methods, so it is {@code false}: the references of a symbol are the places that name it;
     *   <li>{@code java.references.includeDecompiledSources}: the sources of a class file jdtls decompiles to answer a
     *       search. It acts only for a client that declares {@code classFileContentsSupport}, which gabier does not (see
     *       {@link JdtlsCapabilities#extended}): jdtls then answers no place in a class file at all, whatever this says.
     *       It is {@code false} so that the setting does not depend on that.
     *       {@code java.search.scope} stays {@code all}: the test sources are searched too.
     * </ul>
     */
    static Map<String, Object> javaPreferences() {
        return Map.of("java", javaSection());
    }

    /**
     * The preferences of {@link #javaPreferences()} with the JDKs the project chose for its execution environments
     * ({@code java.configuration.runtimes}, see {@link RuntimeSources}): jdtls then binds a new workspace to them from
     * its first import.
     */
    static Map<String, Object> javaPreferences(List<Jdk> runtimes) {
        return javaPreferences(runtimes, new MavenSettings(Map.of(), List.of()));
    }

    /**
     * The preferences of {@link #javaPreferences(List)} with the Maven settings the project gave ({@code
     * java.configuration.maven.*}, see {@link MavenSettings}), as jdtls takes them from the initialization options of
     * its client: it applies the lifecycle mappings and the default action before it imports the projects, so a
     * plugin execution they ignore is not run by the import (observed on the real jdtls, {@code
     * JdtlsMavenReplayTest}).
     */
    static Map<String, Object> javaPreferences(List<Jdk> runtimes, MavenSettings maven) {
        if (runtimes.isEmpty() && maven.values().isEmpty()) {
            return javaPreferences();
        }
        Map<String, Object> configuration = new HashMap<>();
        if (!runtimes.isEmpty()) {
            configuration.putAll(JdtlsRuntimes.configuration(runtimes));
        }
        if (!maven.values().isEmpty()) {
            configuration.put("maven", maven.values());
        }
        Map<String, Object> java = new HashMap<>(javaSection());
        java.put("configuration", configuration);

        return Map.of("java", java);
    }

    /**
     * The settings of the imports of the project, as jdtls takes them from its client: {@code
     * java.completion.importOrder}, {@code java.sources.organizeImports.starThreshold} and {@code staticStarThreshold}
     * (see {@link ImportPreferences} for where they come from). A configuration that lacks one of them leaves jdtls the
     * value it has (checked on the real jdtls: {@code Preferences.update} reads a key only when it is there, and an empty
     * order is no way back to the default), so all three are sent each time, and a setting that no file sets any more is
     * sent with the default of jdtls.
     *
     * <p>jdtls reads neither the preferences of Eclipse of the project nor the settings of VS Code for the imports: it
     * keeps them in the scopes of its own bundle, from what the client sends, and uses the files {@code
     * org.eclipse.jdt.ui.prefs} only for the clean-ups of the save actions, which the client does not ask for (see
     * {@link JdtlsCapabilities#extended}). {@code java.settings.url} feeds the options of the compiler and of the
     * formatter, not the imports.
     */
    static Map<String, Object> imports(ImportSettings settings) {
        return Map.of(
                "java",
                Map.of(
                        "completion",
                                Map.of("importOrder", settings.importOrder().value()),
                        "sources",
                                Map.of(
                                        "organizeImports",
                                        Map.of(
                                                "starThreshold",
                                                        settings.starThreshold().value(),
                                                "staticStarThreshold",
                                                        settings.staticStarThreshold()
                                                                .value()))));
    }

    private static Map<String, Object> javaSection() {
        return Map.of(
                "completion", Map.of("filteredTypes", FILTERED_TYPES),
                "templates", Map.of("typeComment", List.of(" ")),
                "references", Map.of("includeAccessors", false, "includeDecompiledSources", false));
    }

    /**
     * The preferences of {@link #javaPreferences} with the clean-ups of the setting {@code java.cleanup.actions}: the
     * identifiers that {@code java/cleanup} runs on a file, in the order of the list ({@code
     * SaveActionHandler.performManualCleanupActions} and {@code CleanUpRegistry} of Eclipse JDT LS). It is sent with
     * {@code workspace/didChangeConfiguration}, together with the preferences of the start, so that none falls back to
     * its default whatever jdtls does with a configuration that lacks it. The clean-ups run on save only with {@code
     * java.saveActions.cleanup}, which stays false, and the client does not declare {@code canUseInternalSettings}
     * (see {@link JdtlsCapabilities#extended}), which would make jdtls read the clean-ups from the JDT UI preferences of
     * the project instead.
     *
     * @param ids the identifiers of the clean-ups, none to clear the setting
     */
    static Map<String, Object> withCleanUps(List<String> ids) {
        Map<String, Object> java = new HashMap<>(javaSection());
        java.put("cleanup", Map.of("actions", List.copyOf(ids)));

        return Map.of("java", java);
    }
}

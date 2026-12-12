package eu.gabier.cli.application;

import eu.gabier.cli.application.InvalidValuesException.OperationName;
import eu.gabier.cli.domain.Operation;
import eu.gabier.cli.domain.Operations;
import eu.gabier.cli.domain.Parameter;
import eu.gabier.cli.domain.Projects;
import eu.gabier.protocol.DaemonStatus;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Runs an operation on the project the call is about, for a front end that does not know the folder it is called from
 * (so it takes no relative path) and may be asked about several projects. The values are checked as {@link
 * OperationRunner} checks them, and each path must be absolute. The call goes to the daemon of the project that holds
 * its files, which must be one and named at least once. An operation that has no file among its parameters takes one
 * value more, {@code project}, a folder of the project it is about. No call is taken to be about the project the front
 * end was launched in because it names nothing: a caller may work in another one.
 */
public final class ProjectOperations {

    private static final Parameter PROJECT = Parameter.path(
            "project",
            "the absolute path of the folder you work in (the root of the worktree you entered, if you entered one):"
                    + " the call is answered for the project that holds it (the nearest folder at or above it with a"
                    + " .git, else the project the server was started in when the folder is in it)");

    private final Projects projects;

    /**
     * The operations of these projects.
     *
     * @param projects the projects, and the daemon of each
     */
    public ProjectOperations(Projects projects) {
        this.projects = projects;
    }

    /**
     * An operation that is run once the daemon of its project answers.
     *
     * @param run what asks the daemon, which is not asked yet
     * @param project the folder of the project it is run in
     */
    public record Prepared(Supplier<OperationResult> run, Path project) {}

    /**
     * The values a call of this operation gives through {@link #prepare}: its parameters, and {@code project} after them
     * when none of them holds a file.
     */
    public static List<Parameter> parametersOf(Operation operation) {
        return namesFiles(operation)
                ? operation.parameters()
                : Stream.concat(operation.parameters().stream(), Stream.of(PROJECT))
                        .toList();
    }

    /**
     * Checks the values and finds the project of the call, and gives what asks its daemon, which is not asked yet.
     *
     * @throws eu.gabier.shared.error.domain.GeneratorException (the key {@code operation-invalid-values}) when {@link
     *     OperationRunner#run} would, when a path is not absolute, when the files are not all in one project or none is
     *     named, or when {@code project} is missing or is no folder of a project
     * @throws IllegalArgumentException when the operation is not one that asks the daemon for a result to decode
     */
    public Prepared prepare(Operation operation, Map<String, Object> values) {
        var given = new LinkedHashMap<>(values);
        var folder = namesFiles(operation) ? null : given.remove(PROJECT.name());
        var parameters = OperationRunner.parameters(operation, given);
        var project = namesFiles(operation) ? projectOfFiles(operation, parameters) : projectNamed(operation, folder);

        return new Prepared(new OperationRunner(projects.daemonOf(project)).prepare(operation, given), project);
    }

    /** The folder of the project the front end was launched in, whose daemon the front end may start ahead. */
    public Path launched() {
        return projects.launched();
    }

    /** The status of the daemon of this project, which runs: none is started to tell it. */
    public DaemonStatus statusOf(Path project) {
        var reported = new OperationRunner(projects.daemonOf(project)).run(Operations.STATUS, Map.of());

        return ((OperationResult.Reported) reported).status();
    }

    private static boolean namesFiles(Operation operation) {
        return operation.parameters().stream().anyMatch(ProjectOperations::holdsFiles);
    }

    private static boolean holdsFiles(Parameter parameter) {
        return switch (parameter.type()) {
            case PATH, PATHS -> true;
            case STRING, INTEGER, POSITION, BOOLEAN, ARRAY -> false;
        };
    }

    private Path projectNamed(Operation operation, @Nullable Object folder) {
        if (folder == null) {
            throw invalid(operation, PROJECT, "be given: the folder the call is made from is not known");
        }
        if (!(folder instanceof String text)) {
            throw invalid(operation, PROJECT, "be a text");
        }

        return projects.projectHolding(absolute(operation, PROJECT, text))
                .orElseThrow(() -> invalid(
                        operation,
                        PROJECT,
                        "be an existing folder of a project this server reaches: a git clone or worktree, or the"
                                + " project the server was started in (only that one when GABIER_SOCKET is set)"));
    }

    private Path projectOfFiles(Operation operation, Map<String, String> parameters) {
        @Nullable Path project = null;
        for (var parameter : operation.parameters()) {
            var value = parameters.get(parameter.name());
            if (value == null) {
                continue;
            }
            for (var file : filesOf(parameter, value)) {
                var path = absolute(operation, parameter, file);
                var holder = projects.projectOf(path);
                if (project == null) {
                    project = holder;
                } else if (!project.equals(holder)) {
                    throw invalid(
                            operation,
                            parameter,
                            "be in one project: " + path + " is in " + holder + ", the other files of the call are in "
                                    + project);
                }
            }
        }
        if (project == null) {
            var files = operation.parameters().stream()
                    .filter(ProjectOperations::holdsFiles)
                    .findFirst()
                    .orElseThrow();

            throw invalid(operation, files, "name at least one file");
        }

        return project;
    }

    private static List<String> filesOf(Parameter parameter, String value) {
        return switch (parameter.type()) {
            case PATH -> List.of(value);
            case PATHS -> value.lines().toList();
            case STRING, INTEGER, POSITION, BOOLEAN, ARRAY -> List.of();
        };
    }

    private static Path absolute(Operation operation, Parameter parameter, String file) {
        try {
            var path = Path.of(file);
            if (path.isAbsolute()) {
                return path;
            }
        } catch (InvalidPathException notAPath) {
            // Not a path at all: refused below, as a relative one is.
        }

        throw invalid(operation, parameter, "be an absolute path: the folder the call is made from is not known");
    }

    private static InvalidValuesException invalid(Operation operation, Parameter parameter, String expected) {
        return InvalidValuesException.invalid(OperationName.of(operation), parameter.name(), expected);
    }
}

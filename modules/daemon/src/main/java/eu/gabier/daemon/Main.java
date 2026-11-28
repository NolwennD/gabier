package eu.gabier.daemon;

import eu.gabier.protocol.ExitCode;
import eu.gabier.protocol.ProblemMapper;
import eu.gabier.protocol.ProtocolVersion;
import eu.gabier.protocol.SocketLocation;
import eu.gabier.protocol.TerminalText;
import eu.gabier.protocol.UserId;
import eu.gabier.shared.generation.ExcludeFromGeneratedCodeCoverage;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

public final class Main {

    private static final String VERSION_OPTION = "--version";
    private static final String SELF_CHECK_OPTION = "--self-check";
    private static final String IDLE_TIMEOUT = "GABIER_IDLE_TIMEOUT";
    private static final String START_TIMEOUT = "GABIER_START_TIMEOUT";
    private static final Duration DEFAULT_IDLE_DELAY = Duration.ofMinutes(60);
    private static final int FAILED = 1;

    private Main() {}

    @ExcludeFromGeneratedCodeCoverage(
            reason = "The entry point ends in System.exit, which a unit test cannot cover: "
                    + "all its logic is in run, which is tested")
    public static void main(String[] args) {
        var clock = Clock.system(ZoneId.systemDefault());
        JulLog.install(new DatedLines(clock, System.err));
        System.exit(run(
                args,
                System.getenv(),
                Path.of("").toAbsolutePath(),
                Path.of(System.getProperty("user.home")),
                SelfCheck.ofThisRuntime(),
                clock,
                System.out,
                System.err));
    }

    /**
     * Without argument, or with the folder of a project, serves that project on the socket until it is stopped; the
     * project is the argument, else {@code GABIER_PROJECT}, else the nearest folder that holds a {@code .git} from the
     * working directory up, else the working directory, and the socket is the one of that project
     * ({@link SocketLocation}). A refusal (the project, the
     * socket path, another daemon, a socket that is not the user's own) is reported as a problem object on the
     * standard error, with the exit code of its category.
     *
     * @param workingDirectory where the daemon was started: the project by default, and what a relative argument is
     *     relative to
     * @param home the home folder of the user, where the pinned jdtls and the shared indexes are looked for
     * @param clock the time and the zone that begin each line the daemon writes while it serves a project, its log
     */
    static int run(
            String[] args,
            Map<String, String> environment,
            Path workingDirectory,
            Path home,
            SelfCheck selfCheck,
            Clock clock,
            PrintStream out,
            PrintStream err) {
        try {
            return execute(List.of(args), environment, workingDirectory, home, selfCheck, clock, out, err);
        } catch (IOException | RuntimeException failure) {
            var problem = ProblemMapper.toProblem(failure);
            // A refusal of the daemon that serves a project is a line of its log, like the others.
            if (servesAProject(List.of(args))) {
                new DatedLines(clock, err).accept(problem.toText());
            } else {
                err.println(problem.toText());
            }

            return ExitCode.of(problem).value();
        }
    }

    private static int execute(
            List<String> arguments,
            Map<String, String> environment,
            Path workingDirectory,
            Path home,
            SelfCheck selfCheck,
            Clock clock,
            PrintStream out,
            PrintStream err)
            throws IOException {
        if (servesAProject(arguments)) {
            var root = projectRoot(arguments, environment, workingDirectory);

            // What jdtls says is shown as text: a terminal that tails the log must not obey it.
            var errors = new DatedLines(clock, err);

            return serve(
                    socketEnvironment(arguments, environment, root),
                    workingDirectory,
                    clock,
                    out,
                    ProjectServer.jdtls(
                            root,
                            startTimeout(environment),
                            environment,
                            home,
                            line -> errors.accept("jdtls: " + TerminalText.neutralise(line))));
        }
        if (arguments.equals(List.of(VERSION_OPTION))) {
            out.println("gabier-daemon " + ProtocolVersion.CURRENT);

            return ExitCode.SUCCESS.value();
        }
        if (arguments.equals(List.of(SELF_CHECK_OPTION))) {
            return runSelfCheck(selfCheck, out, err);
        }

        throw UsageException.unsupportedArguments(arguments);
    }

    private static boolean servesAProject(List<String> arguments) {
        return arguments.isEmpty()
                || (arguments.size() == 1 && !arguments.getFirst().startsWith("-"));
    }

    /**
     * The folder of the project: the argument, else {@code GABIER_PROJECT}, else the nearest folder from where the daemon
     * was started that holds a {@code .git}, else where it was started ({@link SocketLocation#projectRoot}).
     */
    private static Path projectRoot(List<String> arguments, Map<String, String> environment, Path workingDirectory)
            throws IOException {
        var folder = arguments.isEmpty()
                ? SocketLocation.projectRoot(environment, workingDirectory)
                : workingDirectory.resolve(arguments.getFirst());
        if (!Files.isDirectory(folder)) {
            throw UsageException.notAFolder(folder);
        }

        return folder.toRealPath();
    }

    /** The environment the socket is placed by: a project given as the argument is the project of the socket too. */
    private static Map<String, String> socketEnvironment(
            List<String> arguments, Map<String, String> environment, Path root) {
        if (arguments.isEmpty()) {
            return environment;
        }
        var named = new HashMap<>(environment);
        named.put(SocketLocation.PROJECT, root.toString());

        return named;
    }

    /**
     * Serves on the socket, with the language server of this project behind the methods of the catalogue, until the
     * daemon is stopped, and ends that server then. Apart from {@link #execute}, only the distribution that the {@code
     * native} stage of {@code bin/ci} runs calls it (source set {@code fakeServed}, with the fake language server): the
     * way the daemon picks its server is not in its command line nor in its requests.
     */
    static int serve(
            Map<String, String> environment, Path workingDirectory, Clock clock, PrintStream out, ServedProject project)
            throws IOException {
        var idleDelay = idleDelay(environment);
        var uid = UserId.current();
        var socket = SocketLocation.resolve(environment, uid, workingDirectory);
        // The log of the daemon is its output: what the failure of a request says is written there, with the rest, and
        // each line begins with its time.
        var log = new DatedLines(clock, out);
        var server = DaemonServer.open(
                socket, uid, System::nanoTime, ProcessHandle.current().pid(), project, log);
        idleDelay.ifPresent(server::stoppingWhenIdleFor);
        // A signal (SIGTERM) ends the JVM without serve() returning: the hook removes the socket.
        Runtime.getRuntime().addShutdownHook(server.shutdownHook());
        log.accept("gabier-daemon " + ProtocolVersion.CURRENT + " listening on " + socket);
        log.accept("serving the project " + project.root());
        server.serve();

        return ExitCode.SUCCESS.value();
    }

    /**
     * How long the daemon waits with no client before it stops itself: the minutes of {@code GABIER_IDLE_TIMEOUT},
     * 60 when it is not set, none for {@code 0}.
     *
     * @throws UsageException when the variable is not a whole number of minutes, 0 or more
     */
    private static Optional<Duration> idleDelay(Map<String, String> environment) {
        var value = environment.get(IDLE_TIMEOUT);
        if (value == null) {
            return Optional.of(DEFAULT_IDLE_DELAY);
        }
        var delay = wholeMinutes(value, 0, () -> UsageException.invalidIdleTimeout(value));

        return delay.isZero() ? Optional.empty() : Optional.of(delay);
    }

    /**
     * How long jdtls is given to start, and then to answer each request: the minutes of {@code GABIER_START_TIMEOUT},
     * {@link ProjectServer#TIMEOUT} when it is not set.
     *
     * @throws UsageException when the variable is not a whole number of minutes, 1 or more
     */
    static Duration startTimeout(Map<String, String> environment) {
        var value = environment.get(START_TIMEOUT);

        return value == null
                ? ProjectServer.TIMEOUT
                : wholeMinutes(value, 1, () -> UsageException.invalidStartTimeout(value));
    }

    /**
     * The minutes of a variable, which must be a whole number from {@code least} and fit in nanoseconds, the unit of
     * the clock.
     */
    private static Duration wholeMinutes(String value, long least, Supplier<UsageException> invalid) {
        long minutes;
        try {
            minutes = Long.parseLong(value);
        } catch (NumberFormatException notANumber) {
            throw invalid.get();
        }
        if (minutes < least) {
            throw invalid.get();
        }
        try {
            return Duration.ofNanos(Duration.ofMinutes(minutes).toNanos());
        } catch (ArithmeticException tooLong) {
            throw invalid.get();
        }
    }

    private static int runSelfCheck(SelfCheck selfCheck, PrintStream out, PrintStream err) {
        var problems = selfCheck.problems();
        if (problems.isEmpty()) {
            out.println("self-check ok: " + selfCheck.summary());
            return ExitCode.SUCCESS.value();
        }
        err.println("self-check failed: " + String.join("; ", problems));
        return FAILED;
    }
}

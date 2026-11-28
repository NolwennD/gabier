package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import eu.gabier.protocol.DaemonStatus;
import eu.gabier.protocol.JdtlsState;
import eu.gabier.protocol.ProtocolVersion;
import eu.gabier.protocol.RpcResponse;
import eu.gabier.protocol.SocketLocation;
import eu.gabier.protocol.UserId;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    private static final SelfCheck PASSING = new SelfCheck("eu.gabier.daemon", "org.eclipse.lsp4j");
    private static final SelfCheck FAILING = new SelfCheck(null, null);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-26T08:43:12Z"), ZoneOffset.ofHours(2));
    private static final String TIME = "2026-11-26T10:43:12+02:00";

    @TempDir
    Path directory;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(SelfCheck selfCheck, String... args) {
        return run(Map.of(), selfCheck, args);
    }

    private int run(Map<String, String> environment, SelfCheck selfCheck, String... args) {
        return run(environment, directory, selfCheck, args);
    }

    private int run(Map<String, String> environment, Path workingDirectory, SelfCheck selfCheck, String... args) {
        return Main.run(
                args,
                environment,
                workingDirectory,
                directory.resolve("home"),
                selfCheck,
                CLOCK,
                printStream(out),
                printStream(err));
    }

    private static PrintStream printStream(ByteArrayOutputStream stream) {
        return new PrintStream(stream, true, StandardCharsets.UTF_8);
    }

    private String out() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return err.toString(StandardCharsets.UTF_8);
    }

    @Nested
    class Version {

        @Test
        void printsTheNameAndTheProtocolVersion() {
            run(PASSING, "--version");

            assertThat(out()).isEqualTo("gabier-daemon " + ProtocolVersion.CURRENT + System.lineSeparator());
        }

        @Test
        void printsNothingOnTheStandardError() {
            run(PASSING, "--version");

            assertThat(err()).isEmpty();
        }

        @Test
        void exitsWithStatusZero() {
            assertThat(run(PASSING, "--version")).isZero();
        }

        @Test
        void doesNotRunTheSelfCheck() {
            assertThat(run(FAILING, "--version")).isZero();
        }
    }

    @Nested
    class Usage {

        @Test
        void anotherArgumentIsAUsageErrorAsAProblemObject() {
            assertThat(run(PASSING, "--other")).isEqualTo(2);

            assertThat(out()).isEmpty();
            assertThat(err())
                    .isEqualTo("Usage error: Unsupported arguments; usage: gabier-daemon [<project folder> | --version"
                            + " | --self-check] (usage-error; arguments=--other)" + System.lineSeparator());
        }

        @Test
        void theSelfCheckFollowedByAnotherArgumentIsAUsageError() {
            assertThat(run(FAILING, "--self-check", "--other")).isEqualTo(2);
        }

        @Test
        void theVersionFollowedByAnotherArgumentIsAUsageError() {
            assertThat(run(PASSING, "--version", "--other")).isEqualTo(2);
        }

        @Test
        void twoProjectsAreAUsageError() {
            assertThat(run(PASSING, directory.toString(), directory.toString())).isEqualTo(2);
        }

        @Test
        void aProjectThatIsNotAFolderIsAUsageErrorThatNamesIt() throws IOException {
            var file = Files.writeString(directory.resolve("not-a-folder"), "x");

            assertThat(run(PASSING, file.toString())).isEqualTo(2);

            assertThat(out()).isEmpty();
            assertThat(err())
                    .isEqualTo(TIME + " Usage error: The project " + file + " is not a folder (usage-error; project="
                            + file + ")" + System.lineSeparator());
        }

        @Test
        void aProjectThatDoesNotExistIsAUsageError() {
            assertThat(run(PASSING, "no-such-project")).isEqualTo(2);

            assertThat(err()).contains("(usage-error; project=" + directory.resolve("no-such-project") + ")");
        }
    }

    @Nested
    class SelfCheckOption {

        @Test
        void exitsWithStatusZeroWhenTheCheckPasses() {
            assertThat(run(PASSING, "--self-check")).isZero();
        }

        @Test
        void printsTheSummaryOnTheStandardOutputWhenTheCheckPasses() {
            run(PASSING, "--self-check");

            assertThat(out()).isEqualTo("self-check ok: " + PASSING.summary() + System.lineSeparator());
            assertThat(err()).isEmpty();
        }

        @Test
        void exitsWithStatusOneWhenTheCheckFails() {
            assertThat(run(FAILING, "--self-check")).isEqualTo(1);
        }

        @Test
        void printsEveryProblemOnTheStandardErrorWhenTheCheckFails() {
            run(FAILING, "--self-check");

            assertThat(out()).isEmpty();
            assertThat(err()).startsWith("self-check failed: ").contains(FAILING.problems());
        }
    }

    @Nested
    class StartTimeout {

        @Test
        void isTheBudgetOfProjectServerWhenTheEnvironmentSaysNothing() {
            assertThat(Main.startTimeout(Map.of())).isEqualTo(ProjectServer.TIMEOUT);
        }

        @Test
        void isTheMinutesOfTheEnvironment() {
            assertThat(Main.startTimeout(Map.of("GABIER_START_TIMEOUT", "40"))).isEqualTo(Duration.ofMinutes(40));
            assertThat(Main.startTimeout(Map.of("GABIER_START_TIMEOUT", "1"))).isEqualTo(Duration.ofMinutes(1));
        }

        @Test
        void aBudgetThatIsNotAWholeNumberOfMinutesFromOneOrIsTooLongIsAUsageErrorThatNamesTheVariableAndBindsNothing() {
            var socketPath = directory.resolve("gabier/gabier.sock");
            // 999999999 minutes is about 1900 years: more than the nanoseconds of a Duration of the clock can count.
            for (var value : new String[] {
                "soon", "0", "-5", "1.5", "", " ", "15 ", "999999999", "9223372036854775807", "99999999999999999999"
            }) {
                var environment = Map.of("GABIER_SOCKET", socketPath.toString(), "GABIER_START_TIMEOUT", value);

                assertThat(run(environment, PASSING)).as(value).isEqualTo(2);
                assertThatThrownBy(() -> Main.startTimeout(environment))
                        .as(value)
                        .isInstanceOf(UsageException.class);
            }

            assertThat(err()).contains("GABIER_START_TIMEOUT").contains("(usage-error; ");
            assertThat(socketPath).doesNotExist();
        }
    }

    @Nested
    class Serving {

        private static final String STATUS = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"status\"}\n";
        private static final String STOP = "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"stop\"}\n";

        private Path socket;

        private Path socketPath() {
            return directory.resolve("gabier/gabier.sock");
        }

        private CompletableFuture<Integer> start(Map<String, String> environment, Path expectedSocket)
                throws Exception {
            return start(() -> run(environment, PASSING), expectedSocket);
        }

        private CompletableFuture<Integer> start(java.util.function.IntSupplier run, Path expectedSocket)
                throws Exception {
            socket = expectedSocket;
            var daemon = CompletableFuture.supplyAsync(run::getAsInt);
            for (var attempt = 0; attempt < 500 && !daemon.isDone() && !listening(socket); attempt++) {
                TimeUnit.MILLISECONDS.sleep(20);
            }
            assertThat(socket).exists();

            return daemon;
        }

        private CompletableFuture<Integer> start() throws Exception {
            return start(Map.of("GABIER_SOCKET", socketPath().toString()), socketPath());
        }

        /**
         * Whether the daemon accepts a connection on the socket, which is what "listening" means. The file of the
         * socket exists from the {@code bind} of the daemon, before its {@code listen}: a client that connects as soon
         * as the file is there is refused now and then (the way {@code DaemonLauncher} waits is the same).
         */
        private static boolean listening(Path socket) {
            try (var channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
                channel.connect(UnixDomainSocketAddress.of(socket));

                return true;
            } catch (IOException notYet) {
                return false;
            }
        }

        private Client connect() throws IOException {
            return new Client(socket);
        }

        private String ask(String request) throws IOException {
            try (var client = connect()) {
                return client.ask(request);
            }
        }

        @Test
        void listensOnTheSocketOfTheEnvironmentUntilItIsAskedToStop() throws Exception {
            var daemon = start();

            assertThat(ask(STATUS))
                    .contains("\"result\"")
                    .contains("\"pid\":" + ProcessHandle.current().pid());
            ask(STOP);

            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
            assertThat(socket).doesNotExist();
            assertThat(out())
                    .isEqualTo(TIME + " gabier-daemon " + ProtocolVersion.CURRENT + " listening on " + socket
                            + System.lineSeparator() + TIME + " serving the project " + directory.toRealPath()
                            + System.lineSeparator());
            assertThat(err()).isEmpty();
        }

        private DaemonStatus status() throws IOException {
            var answer = RpcResponse.parse(ask(STATUS));

            return DaemonStatus.of(((RpcResponse.Success) answer).result());
        }

        @Test
        void writesWhatAFailedRequestSaysToItsOutputWhichIsItsLog() throws Exception {
            var project = new ScriptedProject(directory, null).whoseRequestsBreak();
            var daemon = start(
                    () -> {
                        try {
                            return Main.serve(
                                    Map.of("GABIER_SOCKET", socketPath().toString()),
                                    directory,
                                    CLOCK,
                                    printStream(out),
                                    project);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    },
                    socketPath());

            ask("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"diagnostics\",\"params\":{\"files\":\"A.java\"}}\n");
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
            assertThat(out())
                    .contains(TIME + " request diagnostics failed: eu.gabier.daemon.JdtlsException: jdtls broke")
                    .doesNotContain("A.java");
        }

        @Test
        void stopsWhenIdleAfterSixtyMinutesByDefault() throws Exception {
            var daemon = start();

            assertThat(status().idle().orElseThrow().timeout()).isEqualTo(Duration.ofMinutes(60));
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void stopsWhenIdleAfterTheMinutesOfTheEnvironment() throws Exception {
            var daemon =
                    start(Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_IDLE_TIMEOUT", "15"), socketPath());

            assertThat(status().idle().orElseThrow().timeout()).isEqualTo(Duration.ofMinutes(15));
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void neverStopsWhenIdleWhenTheEnvironmentSaysZero() throws Exception {
            var daemon =
                    start(Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_IDLE_TIMEOUT", "0"), socketPath());

            assertThat(status().idle()).isEmpty();
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void aDelayThatIsNotAWholeNumberOfMinutesOrIsTooLongIsAUsageErrorThatNamesTheVariableAndBindsNothing() {
            // 999999999 minutes is about 1900 years: more than the clock of the daemon, in nanoseconds, can count.
            for (var value :
                    new String[] {"soon", "-5", "1.5", "", "999999999", "9223372036854775807", "99999999999999999999"
                    }) {
                var environment = Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_IDLE_TIMEOUT", value);

                assertThat(run(environment, PASSING)).isEqualTo(2);
            }

            assertThat(err()).contains("GABIER_IDLE_TIMEOUT").contains("(usage-error; ");
            assertThat(socketPath()).doesNotExist();
        }

        @Test
        void servesTheWorkingDirectoryByDefaultWithoutStartingJdtls() throws Exception {
            var daemon = start();

            assertThat(status().project()).isEqualTo(directory.toRealPath());
            assertThat(status().jdtls()).isEqualTo(JdtlsState.NOT_STARTED);
            ask(STOP);

            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        }

        @Test
        void servesTheProjectOfTheEnvironmentRatherThanTheWorkingDirectory() throws Exception {
            var project = Files.createDirectory(directory.resolve("from-the-environment"));
            var daemon = start(
                    Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_PROJECT", project.toString()),
                    socketPath());

            assertThat(status().project()).isEqualTo(project.toRealPath());
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void servesTheProjectOfTheArgumentRatherThanTheEnvironmentOnceRelativeToTheWorkingDirectory() throws Exception {
            Files.createDirectory(directory.resolve("from-the-argument"));
            var environment = Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_PROJECT", "/does/not/matter");
            var daemon = start(() -> run(environment, directory, PASSING, "from-the-argument"), socketPath());

            assertThat(status().project())
                    .isEqualTo(directory.resolve("from-the-argument").toRealPath());
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void startsJdtlsAtTheFirstRequestThatNeedsItAndSaysWhyItCannotWhenItHasNoLauncher() throws Exception {
            var daemon = start();

            var refusal = ask("""
                {"jsonrpc":"2.0","id":3,"method":"diagnostics","params":{"files":"%s"}}
                """.formatted(directory.resolve("File.java")));

            assertThat(refusal)
                    .contains("\"key\":\"jdtls-start-failed\"")
                    .contains("no jdtls found")
                    .contains("\"project\":\"" + directory.toRealPath() + "\"");
            assertThat(status().jdtls()).isEqualTo(JdtlsState.FAILED);
            ask(STOP);

            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        }

        @Test
        void tellsOnItsStandardErrorWhatHappensToJdtls() throws Exception {
            var launcher = Files.writeString(directory.resolve("jdtls"), """
                #!/bin/sh
                exit 3
                """);
            Files.setPosixFilePermissions(launcher, PosixFilePermissions.fromString("rwx------"));
            var environment = Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_JDTLS", launcher.toString());
            var daemon = start(() -> run(environment, PASSING), socketPath());

            assertThat(ask("""
                {"jsonrpc":"2.0","id":3,"method":"diagnostics","params":{"files":"%s"}}
                """.formatted(directory.resolve("File.java"))))
                    .contains("\"key\":\"jdtls-start-failed\"")
                    .contains("jdtls exited with code 3");
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
            assertThat(err()).contains(TIME + " jdtls: jdtls started, pid ");
        }

        @Test
        void neutralisesWhatJdtlsSaysBeforeItReachesTheStandardError() throws Exception {
            // A launcher that sends a status whose message holds an escape sequence (clear the screen), then leaves.
            var launcher = Files.writeString(directory.resolve("jdtls"), """
                #!/bin/sh
                body='{"jsonrpc":"2.0","method":"language/status","params":{"type":"Message","message":"red\\u001b[2Jgone"}}'
                printf 'Content-Length: %s\\r\\n\\r\\n%s' "${#body}" "$body"
                sleep 1
                exit 3
                """);
            Files.setPosixFilePermissions(launcher, PosixFilePermissions.fromString("rwx------"));
            var environment = Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_JDTLS", launcher.toString());
            var daemon = start(() -> run(environment, PASSING), socketPath());

            ask("""
                {"jsonrpc":"2.0","id":3,"method":"diagnostics","params":{"files":"%s"}}
                """.formatted(directory.resolve("File.java")));
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
            assertThat(err())
                    .contains(TIME + " jdtls: jdtls status Message: red\\u001b[2Jgone")
                    .doesNotContain("\u001b");
        }

        @Test
        void datesWhatJdtlsWritesOnItsStandardErrorBeforeItReachesTheLog() throws Exception {
            var launcher = Files.writeString(directory.resolve("jdtls"), """
                #!/bin/sh
                echo "an exception of jdtls" >&2
                echo "red\033[2Jgone" >&2
                exit 3
                """);
            Files.setPosixFilePermissions(launcher, PosixFilePermissions.fromString("rwx------"));
            var environment = Map.of("GABIER_SOCKET", socketPath().toString(), "GABIER_JDTLS", launcher.toString());
            var daemon = start(() -> run(environment, PASSING), socketPath());

            ask("""
                {"jsonrpc":"2.0","id":3,"method":"diagnostics","params":{"files":"%s"}}
                """.formatted(directory.resolve("File.java")));
            ask(STOP);

            daemon.orTimeout(10, TimeUnit.SECONDS).join();
            assertThat(awaited(() -> err().contains("an exception of jdtls"))).isTrue();
            assertThat(err())
                    .contains(TIME + " jdtls: an exception of jdtls")
                    .contains(TIME + " jdtls: red\\u001b[2Jgone")
                    .doesNotContain("\u001b");
        }

        private static boolean awaited(java.util.function.BooleanSupplier condition) throws InterruptedException {
            for (var attempt = 0; attempt < 500 && !condition.getAsBoolean(); attempt++) {
                TimeUnit.MILLISECONDS.sleep(20);
            }

            return condition.getAsBoolean();
        }

        @Test
        void listensOnTheSocketOfTheProjectInTheRuntimeDirectoryOfTheUserWhenTheEnvironmentHasNoOverride()
                throws Exception {
            var runtimeDirectory = Files.createDirectory(directory.resolve("run"));
            var environment = Map.of("XDG_RUNTIME_DIR", runtimeDirectory.toString());
            var expected = SocketLocation.resolve(environment, UserId.current(), directory);

            var daemon = start(environment, expected);

            assertThat(expected.getParent()).isEqualTo(runtimeDirectory.resolve("gabier"));
            assertThat(expected.getFileName().toString()).startsWith(directory.getFileName() + "-");
            ask(STOP);
            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        }

        @Test
        void servesTheRootOfTheProjectFromASubfolderOnTheSocketOfThatRoot() throws Exception {
            var runtimeDirectory = Files.createDirectory(directory.resolve("run"));
            var root = Files.createDirectories(directory.resolve("worktree"));
            Files.createFile(root.resolve(".git"));
            var subfolder = Files.createDirectories(root.resolve("modules/daemon"));
            var environment = Map.of("XDG_RUNTIME_DIR", runtimeDirectory.toString());
            var expected = SocketLocation.resolve(environment, UserId.current(), root);

            var daemon = start(() -> run(environment, subfolder, PASSING), expected);

            assertThat(status().project()).isEqualTo(root.toRealPath());
            ask(STOP);
            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        }

        @Test
        void listensOnTheSocketOfTheProjectOfTheArgument() throws Exception {
            var runtimeDirectory = Files.createDirectory(directory.resolve("run"));
            var project = Files.createDirectory(directory.resolve("from-the-argument"));
            var environment = Map.of("XDG_RUNTIME_DIR", runtimeDirectory.toString());
            var expected = SocketLocation.resolve(environment, UserId.current(), project);

            var daemon = start(() -> run(environment, directory, PASSING, "from-the-argument"), expected);

            assertThat(status().project()).isEqualTo(project.toRealPath());
            ask(STOP);
            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        }

        @Test
        void refusesAPathThatIsTooLongBeforeAnyBind() {
            var longPath = "/" + "a".repeat(119);

            assertThat(run(Map.of("GABIER_SOCKET", longPath), PASSING)).isEqualTo(2);

            assertThat(out()).isEmpty();
            assertThat(err())
                    .startsWith(TIME + " Socket path too long: ")
                    .contains("(socket-path-too-long; ")
                    .contains("length=120")
                    .contains("limit=107")
                    .contains("override=GABIER_SOCKET");
        }

        @Test
        void refusesToStartWhenAnotherDaemonAnswers() throws Exception {
            var first = start();

            assertThat(run(Map.of("GABIER_SOCKET", socket.toString()), PASSING)).isEqualTo(2);

            assertThat(err()).contains("(daemon-already-running; ");
            ask(STOP);
            first.orTimeout(10, TimeUnit.SECONDS).join();
        }

        @Test
        void isAnInternalErrorWhenTheSocketCannotBeSetUp() throws IOException {
            var file = Files.writeString(directory.resolve("file"), "x");

            assertThat(run(
                            Map.of(
                                    "GABIER_SOCKET",
                                    file.resolve("gabier/gabier.sock").toString()),
                            PASSING))
                    .isEqualTo(1);

            assertThat(err()).contains("(socket-unavailable; ");
        }

        @Test
        void isAnInternalErrorWithoutLeakWhenTheSocketCannotBeRemovedAtTheEnd() throws Exception {
            var daemon = start();

            try (var client = connect()) {
                assertThat(client.ask(STATUS)).contains("\"result\"");
                Files.delete(socket);
                Files.createFile(Files.createDirectory(socket).resolve("inside"));
                client.ask(STOP);
            }

            assertThat(daemon.orTimeout(10, TimeUnit.SECONDS).join()).isEqualTo(1);
            assertThat(err())
                    .isEqualTo(
                            TIME + " Internal server error: An internal error occurred, and it is not described here "
                                    + "(internal-server-error)" + System.lineSeparator());
        }
    }

    /** A client of the daemon, as the cli is one. */
    private static final class Client implements AutoCloseable {

        private final SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        private final BufferedReader reader =
                new BufferedReader(new InputStreamReader(Channels.newInputStream(channel), StandardCharsets.UTF_8));

        Client(Path socket) throws IOException {
            channel.connect(UnixDomainSocketAddress.of(socket));
        }

        String ask(String request) throws IOException {
            channel.write(ByteBuffer.wrap(request.getBytes(StandardCharsets.UTF_8)));

            return reader.readLine();
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }
}

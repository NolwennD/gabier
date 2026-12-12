package eu.gabier.cli.infrastructure.primary.mcp;

import static eu.gabier.cli.infrastructure.primary.mcp.McpExchange.at;
import static eu.gabier.cli.infrastructure.primary.mcp.McpExchange.exchange;
import static eu.gabier.cli.infrastructure.primary.mcp.McpExchange.modern;
import static eu.gabier.cli.infrastructure.primary.mcp.McpExchange.modernCall;
import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.protocol.DaemonStatus;
import eu.gabier.protocol.DiagnosedFiles;
import eu.gabier.protocol.FileDiagnostics;
import eu.gabier.protocol.FileDiagnostics.Diagnosis;
import eu.gabier.protocol.FileDiagnostics.Severity;
import eu.gabier.protocol.ImportSettings;
import eu.gabier.protocol.JdtlsProgress;
import eu.gabier.protocol.JdtlsState;
import eu.gabier.protocol.Json;
import eu.gabier.protocol.RanTests;
import eu.gabier.protocol.SelectedTests;
import eu.gabier.shared.error.domain.GeneratorException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/** A call acts on the project of its file: the clone the server was launched in, or a worktree entered afterwards. */
class CallingInSeveralProjectsTest {

    private static final Path CLONE = Path.of("/work/clone");
    private static final Path WORKTREE = Path.of("/work/clone/trees/tree");
    private static final String CLEAN = new DiagnosedFiles(List.of()).toJson();

    private final StubDaemon inClone = new StubDaemon().answering(CLEAN);
    private final StubDaemon inWorktree = new StubDaemon().answering(CLEAN);
    private final FakeProjects projects =
            FakeProjects.launchedIn(CLONE, inClone).and(WORKTREE, inWorktree);

    private static String diagnose(String id, String file) {
        return modernCall(id, "diagnostics", "{\"files\":[\"" + file + "\"]}");
    }

    private static String statusOf(String phase, String task) {
        return new DaemonStatus(
                        "0.1",
                        4242,
                        Duration.ofSeconds(20),
                        CLONE,
                        JdtlsState.STARTING,
                        Optional.empty(),
                        ImportSettings.DEFAULTS,
                        Optional.of(new JdtlsProgress(JdtlsProgress.Phase.valueOf(phase), task, Duration.ofSeconds(9))))
                .toJson();
    }

    @Test
    void sendsACallToTheDaemonOfTheProjectOfItsFile() {
        var answers = exchange(
                McpExchange.serverOf(projects, McpExchange.noWarmUp()),
                diagnose("1", "/work/clone/trees/tree/src/A.java"),
                diagnose("2", "/work/clone/src/B.java"));

        assertThat(answers).hasSize(2);
        assertThat(inWorktree.asked())
                .containsExactly(new StubDaemon.Asked(
                        "diagnostics", Map.of("files", "/work/clone/trees/tree/src/A.java"), false));
        assertThat(inClone.asked())
                .containsExactly(new StubDaemon.Asked("diagnostics", Map.of("files", "/work/clone/src/B.java"), false));
    }

    /**
     * A tool whose call names no file, with its other arguments, and what the daemon of each project answers it. The
     * answer of the clone is the one that would pass for a good news in the worktree.
     */
    record NoFileCall(String tool, String others, String fromClone, String fromWorktree) {

        @Override
        public String toString() {
            return tool;
        }
    }

    static Stream<NoFileCall> callsThatNameNoFile() {
        var passed = new RanTests(1, 0, List.of()).toJson();
        var failed = new RanTests(
                        0,
                        0,
                        List.of(new RanTests.Failure(
                                "demo.LedgerTest",
                                Optional.of("withdraws"),
                                "java.lang.AssertionError",
                                "no",
                                Optional.empty())))
                .toJson();
        var broken = new DiagnosedFiles(List.of(new FileDiagnostics(
                        "/work/clone/trees/tree/A.java", List.of(new Diagnosis(Severity.ERROR, 0, 0, "broken")))))
                .toJson();

        return Stream.of(
                new NoFileCall("status", "", statusOf("IMPORTING", "Clone"), statusOf("IMPORTING", "Worktree")),
                new NoFileCall("diagnostics-all", "", CLEAN, broken),
                new NoFileCall(
                        "affected-tests-changed",
                        "",
                        new SelectedTests(List.of()).toJson(),
                        new SelectedTests(List.of("demo.LedgerTest")).toJson()),
                new NoFileCall("test", "\"classes\":[\"demo.LedgerTest\"],\"timeout\":60", passed, failed),
                new NoFileCall("test-changed", "\"timeout\":60", passed, failed));
    }

    private static String callOf(NoFileCall call, String project) {
        var named = project.isEmpty() ? "" : "\"project\":\"" + project + "\"";
        var separator = named.isEmpty() || call.others().isEmpty() ? "" : ",";

        return modernCall("1", call.tool(), "{" + call.others() + separator + named + "}");
    }

    @ParameterizedTest
    @MethodSource("callsThatNameNoFile")
    void refusesACallThatNamesNoFileAndNoProjectRatherThanAnswerForTheProjectOfTheLaunch(NoFileCall call) {
        var clone = new StubDaemon().answering(call.fromClone());
        var worktree = new StubDaemon().answering(call.fromWorktree());
        var server = McpExchange.serverOf(
                FakeProjects.launchedIn(CLONE, clone).and(WORKTREE, worktree), McpExchange.noWarmUp());

        var answer = exchange(server, callOf(call, "")).getFirst();

        assertThat(at(answer, "result", "isError")).isEqualTo(true);
        assertThat(at(answer, "result", "structuredContent", "detail"))
                .isEqualTo("The value project of the operation " + call.tool()
                        + " must be given: the folder the call is made from is not known");
        assertThat(clone.asked()).isEmpty();
        assertThat(worktree.asked()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("callsThatNameNoFile")
    void sendsACallThatNamesNoFileToTheDaemonOfTheProjectItNames(NoFileCall call) {
        var clone = new StubDaemon().answering(call.fromClone());
        var worktree = new StubDaemon().answering(call.fromWorktree());
        var server = McpExchange.serverOf(
                FakeProjects.launchedIn(CLONE, clone).and(WORKTREE, worktree), McpExchange.noWarmUp());

        var answer = exchange(server, callOf(call, WORKTREE.toString())).getFirst();

        assertThat(at(answer, "result", "structuredContent")).isEqualTo(Json.parse(call.fromWorktree()));
        assertThat(worktree.asked()).extracting(StubDaemon.Asked::method).containsExactly(call.tool());
        assertThat(clone.asked()).isEmpty();
    }

    /** An empty list names no file either: it must not be taken for a call about the project of the launch. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "diagnostics|{\"files\":[]}",
                "affected-tests|{\"files\":[]}",
                "move|{\"files\":[],\"package\":\"demo\",\"dryRun\":false}"
            })
    void refusesAnEmptyListOfFilesRatherThanAnswerForTheProjectOfTheLaunch(String tool, String arguments) {
        var answer = exchange(McpExchange.serverOf(projects, McpExchange.noWarmUp()), modernCall("1", tool, arguments))
                .getFirst();

        assertThat(at(answer, "result", "structuredContent", "detail"))
                .isEqualTo("The value files of the operation " + tool + " must name at least one file");
        assertThat(inClone.asked()).isEmpty();
        assertThat(inWorktree.asked()).isEmpty();
    }

    @Test
    void refusesTheFilesOfOneCallThatAreInTwoProjectsAndAsksNoDaemon() {
        var answers = exchange(McpExchange.serverOf(projects, McpExchange.noWarmUp()), modernCall("1", "move", """
            {"files":["/work/clone/trees/tree/A.java","/work/clone/B.java"],"package":"demo","dryRun":false}\
            """));

        assertThat(at(answers.getFirst(), "result", "isError")).isEqualTo(true);
        assertThat(at(answers.getFirst(), "result", "structuredContent", "key")).isEqualTo("operation-invalid-values");
        assertThat((String) at(answers.getFirst(), "result", "structuredContent", "detail"))
                .startsWith("The value files of the operation move must be in one project: ");
        assertThat(inClone.asked()).isEmpty();
        assertThat(inWorktree.asked()).isEmpty();
    }

    @Test
    void refusesARelativePathAndSaysToGiveAnAbsoluteOneAsTheServerDoesNotKnowTheFolderOfTheSession() {
        var answers = exchange(McpExchange.serverOf(projects, McpExchange.noWarmUp()), diagnose("1", "src/A.java"));

        assertThat(at(answers.getFirst(), "result", "isError")).isEqualTo(true);
        assertThat(at(answers.getFirst(), "result", "structuredContent", "detail"))
                .isEqualTo("The value files of the operation diagnostics must be an absolute path: "
                        + "the folder the call is made from is not known");
        assertThat(inClone.asked()).isEmpty();
        assertThat(inWorktree.asked()).isEmpty();
    }

    @Test
    void doesNotMakeACallForAnotherProjectWaitForTheStartOfTheDaemonOfTheLaunch() throws Exception {
        var go = new CountDownLatch(1);
        var warmUp = WarmUp.inBackground(
                () -> {
                    try {
                        go.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                },
                McpExchange.silent());

        try (var session = new McpSession(McpExchange.serverOf(projects, warmUp))) {
            session.send(modern("1", "server/discover"));
            session.send(diagnose("2", "/work/clone/trees/tree/A.java"));

            var answers = List.of(session.next(), session.next());

            assertThat(answers)
                    .extracting(answer -> at(answer, "id"))
                    .containsExactlyInAnyOrder(McpExchange.number(1), McpExchange.number(2));
            assertThat(go.getCount()).isOne();
            go.countDown();
        }
    }

    @Test
    void doesNotTakeTheStartOfTheDaemonOfTheLaunchForThatOfTheProjectOfAStatus() throws Exception {
        var go = new CountDownLatch(1);
        var warmUp = WarmUp.inBackground(
                () -> {
                    try {
                        go.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                },
                McpExchange.silent());
        var worktree = new StubDaemon()
                .failing(GeneratorException.badRequest(() -> "daemon-not-running")
                        .message("no daemon")
                        .build());
        var server =
                McpExchange.serverOf(FakeProjects.launchedIn(CLONE, inClone).and(WORKTREE, worktree), warmUp);

        try (var session = new McpSession(server)) {
            session.send(modern("1", "server/discover"));
            session.send(modernCall("2", "status", "{\"project\":\"/work/clone/trees/tree\"}"));
            var first = session.next();
            var second = session.next();
            var status = at(first, "id").equals(McpExchange.number(2)) ? first : second;

            assertThat(at(status, "result", "structuredContent", "key")).isEqualTo("daemon-not-running");
            go.countDown();
        }
    }

    @Test
    void tellsHowTheCallGoesFromTheDaemonOfTheProjectOfTheCallNotOfTheLaunch() throws Exception {
        var release = new CountDownLatch(1);
        var cloneDaemon = new StubDaemon().reportingStatus(statusOf("LAUNCHING", "Start the runtime"));
        var worktreeDaemon = new StubDaemon()
                .answering(CLEAN)
                .reportingStatus(statusOf("IMPORTING", "Build model"))
                .holding(release);
        var time = new ManualTime();

        try (var session = new McpSession(McpExchange.serverOf(
                FakeProjects.launchedIn(CLONE, cloneDaemon).and(WORKTREE, worktreeDaemon), time))) {
            session.send(
                    modernCall("1", "diagnostics", "{\"files\":[\"/work/clone/trees/tree/A.java\"]}", "\"token\""));
            worktreeDaemon.awaitAsked();
            time.advance(Duration.ofSeconds(5));
            time.tick();

            var notice = session.next();

            assertThat((String) at(notice, "params", "message")).contains("Build model");
            assertThat(cloneDaemon.asked()).isEmpty();
            release.countDown();
            session.next();
        }
    }
}

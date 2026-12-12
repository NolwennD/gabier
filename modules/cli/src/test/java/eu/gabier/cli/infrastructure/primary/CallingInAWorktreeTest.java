package eu.gabier.cli.infrastructure.primary;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.cli.Gabier;
import eu.gabier.protocol.DaemonStatus;
import eu.gabier.protocol.DiagnosedFiles;
import eu.gabier.protocol.FileDiagnostics;
import eu.gabier.protocol.FileDiagnostics.Diagnosis;
import eu.gabier.protocol.FileDiagnostics.Severity;
import eu.gabier.protocol.JdtlsState;
import eu.gabier.protocol.Json;
import eu.gabier.protocol.JsonRpc;
import eu.gabier.protocol.RanTests;
import eu.gabier.protocol.SelectedTests;
import eu.gabier.protocol.SocketLocation;
import eu.gabier.protocol.UserId;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@code gabier mcp} launched in a clone, and an agent that entered a worktree inside it afterwards: each project has its
 * own daemon on its own socket, and a tool whose call names no file answers for the folder the agent says it works in.
 */
class CallingInAWorktreeTest extends CliTest {

    private Path clone;
    private Path worktree;

    @BeforeEach
    void aCloneWithAWorktreeInsideIt() throws IOException {
        clone = Files.createDirectories(directory.toRealPath().resolve("clone"));
        Files.createDirectory(clone.resolve(".git"));
        worktree = Files.createDirectories(clone.resolve("trees/tree"));
        Files.writeString(worktree.resolve(".git"), "gitdir: ../../.git/worktrees/tree\n");
        Files.createDirectory(directory.resolve("gabier"));
    }

    /**
     * Each tool whose call names no file, its other arguments, and what the daemon of the clone and that of the worktree
     * answer it: the two differ, so that the answer says which one spoke.
     */
    static Stream<Arguments> toolsThatNameNoFile() {
        var inClone = new DaemonStatus("0.1", 4242, Duration.ofSeconds(1), Path.of("/work/clone"), JdtlsState.READY);
        var inTree = new DaemonStatus("0.1", 4243, Duration.ofSeconds(1), Path.of("/work/tree"), JdtlsState.READY);
        var broken = new DiagnosedFiles(List.of(new FileDiagnostics(
                        "/work/tree/A.java", List.of(new Diagnosis(Severity.ERROR, 0, 0, "broken")))))
                .toJson();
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
        var passed = new RanTests(1, 0, List.of()).toJson();

        return Stream.of(
                Arguments.of("status", "", inClone.toJson(), inTree.toJson()),
                Arguments.of("diagnostics-all", "", new DiagnosedFiles(List.of()).toJson(), broken),
                Arguments.of(
                        "affected-tests-changed",
                        "",
                        new SelectedTests(List.of()).toJson(),
                        new SelectedTests(List.of("demo.LedgerTest")).toJson()),
                Arguments.of("test", "\"classes\":[\"demo.LedgerTest\"],\"timeout\":60,", passed, failed),
                Arguments.of("test-changed", "\"timeout\":60,", passed, failed));
    }

    /** The daemon of the project in this folder, on the socket where the cli looks for it. */
    private ScriptedDaemon daemonOf(Path project, String result) throws IOException {
        var socket = SocketLocation.resolve(environment(project), UserId.current(), project);

        return new ScriptedDaemon(socket, JsonRpc.success("1", result));
    }

    private Map<String, String> environment(Path project) {
        return Map.of(
                SocketLocation.PROJECT,
                project.toString(),
                "XDG_RUNTIME_DIR",
                directory.toString(),
                "PATH",
                directory.resolve("no-bin").toString());
    }

    @ParameterizedTest
    @MethodSource("toolsThatNameNoFile")
    void answersForTheWorktreeAndAsksNothingOfTheProjectOfTheLaunch(
            String tool, String others, String fromClone, String fromWorktree) throws IOException {
        var call = """
            {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"%s","arguments":{%s"project":%s},\
            "_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28",\
            "io.modelcontextprotocol/clientCapabilities":{}}}}
            """.formatted(tool, others, Json.quote(worktree.toString()));
        try (var inClone = daemonOf(clone, fromClone);
                var inWorktree = daemonOf(worktree, fromWorktree)) {
            var exit = Gabier.run(
                    new String[] {"mcp"},
                    environment(clone),
                    new ByteArrayInputStream(call.getBytes(StandardCharsets.UTF_8)),
                    printStream(out),
                    printStream(err));

            assertThat(exit).isZero();
            assertThat(out().lines())
                    .singleElement()
                    .satisfies(answer -> assertThat(Json.parse(answer))
                            .extracting("result")
                            .extracting("structuredContent")
                            .isEqualTo(Json.parse(fromWorktree)));
            assertThat(inWorktree.requests()).hasSize(1);
            assertThat(inClone.requests()).isEmpty();
        }
    }
}

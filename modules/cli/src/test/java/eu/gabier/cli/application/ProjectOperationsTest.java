package eu.gabier.cli.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import eu.gabier.cli.domain.Daemon;
import eu.gabier.cli.domain.DaemonReply;
import eu.gabier.cli.domain.DaemonStart;
import eu.gabier.cli.domain.Operation;
import eu.gabier.cli.domain.Operations;
import eu.gabier.cli.domain.Parameter;
import eu.gabier.cli.domain.Projects;
import eu.gabier.protocol.DaemonStatus;
import eu.gabier.protocol.DiagnosedFiles;
import eu.gabier.protocol.JdtlsState;
import eu.gabier.protocol.Json;
import eu.gabier.shared.error.domain.GeneratorException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** An operation runs in the project of the files it names, whichever project the front end was launched in. */
class ProjectOperationsTest {

    private static final Path MAIN = Path.of("/work/main");
    private static final Path TREE = Path.of("/work/main/.claude/worktrees/tree");

    private final TalkingDaemon main = new TalkingDaemon();
    private final TalkingDaemon tree = new TalkingDaemon();
    private final ProjectOperations operations = new ProjectOperations(new TwoProjects());

    @Test
    void runsInTheProjectOfTheFileItNames() {
        var prepared = operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of(TREE + "/src/A.java")));

        prepared.run().get();

        assertThat(prepared.project()).isEqualTo(TREE);
        assertThat(tree.asked).containsExactly(Map.of("files", TREE + "/src/A.java"));
        assertThat(main.asked).isEmpty();
    }

    @Test
    void runsInTheLaunchedProjectForAFileOfIt() {
        operations
                .prepare(Operations.DIAGNOSTICS, Map.of("files", List.of(MAIN + "/src/A.java")))
                .run()
                .get();

        assertThat(main.asked).hasSize(1);
        assertThat(tree.asked).isEmpty();
    }

    @Test
    void runsInTheProjectOfAListOfFilesThatAreInOne() {
        var prepared = operations.prepare(
                Operations.MOVE,
                Map.of("files", List.of(TREE + "/A.java", TREE + "/src/B.java"), "package", "demo", "dryRun", false));

        assertThat(prepared.project()).isEqualTo(TREE);
    }

    @Test
    void refusesFilesOfTwoProjectsBeforeAskingAnyDaemon() {
        var refused = catchThrowable(() -> operations.prepare(
                Operations.MOVE,
                Map.of("files", List.of(TREE + "/A.java", MAIN + "/B.java"), "package", "demo", "dryRun", false)));

        assertThat(refused)
                .isInstanceOf(GeneratorException.class)
                .hasMessage("The value files of the operation move must be in one project: " + MAIN + "/B.java is in "
                        + MAIN + ", the other files of the call are in " + TREE);
        assertThat(main.asked).isEmpty();
        assertThat(tree.asked).isEmpty();
    }

    @Test
    void refusesARelativePathAndSaysToGiveAnAbsoluteOne() {
        var refused = catchThrowable(
                () -> operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of("src/A.java"))));

        assertThat(refused)
                .isInstanceOf(GeneratorException.class)
                .hasMessage("The value files of the operation diagnostics must be an absolute path: "
                        + "the folder the call is made from is not known");
    }

    @Test
    void refusesARelativePathAmongTheFilesOfAList() {
        var refused = catchThrowable(() -> operations.prepare(
                Operations.MOVE,
                Map.of("files", List.of(TREE + "/A.java", "B.java"), "package", "demo", "dryRun", false)));

        assertThat(refused)
                .isInstanceOf(GeneratorException.class)
                .hasMessage("The value files of the operation move must be an absolute path: "
                        + "the folder the call is made from is not known");
    }

    @Test
    void refusesWhatIsNoPathAtAll() {
        var refused = catchThrowable(
                () -> operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of("/work/A\0.java"))));

        assertThat(refused).isInstanceOf(GeneratorException.class).hasMessageContaining("must be an absolute path");
    }

    @Test
    void checksTheValuesAsTheRunnerDoesBeforeItLooksForAProject() {
        var empty = catchThrowable(() -> operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of(""))));
        var unknown = catchThrowable(() ->
                operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of("/work/A.java"), "verbose", true)));

        assertThat(empty).hasMessage("The value files of the operation diagnostics must not have an empty element");
        assertThat(unknown).hasMessage("The operation diagnostics takes no value named verbose");
    }

    @Test
    void leavesOutAnOptionalValueThatIsNotGivenAndLooksOnlyAtTheValuesThatAreFiles() {
        var optional = new Operation(
                "diagnostics",
                "the problems of a file",
                "",
                List.of(),
                List.of(
                        Parameter.path("file", "the file"),
                        Parameter.string("note", "a text that is no file"),
                        new Parameter("hint", Parameter.Type.STRING, false, "a hint")));

        var prepared = operations.prepare(optional, Map.of("file", TREE + "/A.java", "note", "src/A.java"));

        assertThat(prepared.project()).isEqualTo(TREE);
    }

    @Test
    void runsAnOperationThatNamesNoFileInTheProjectOfTheFolderItGives() {
        var prepared = operations.prepare(Operations.STATUS, Map.of("project", TREE + "/src"));

        assertThat(prepared.project()).isEqualTo(TREE);
        assertThat(operations.launched()).isEqualTo(MAIN);
    }

    @Test
    void refusesAnOperationThatNamesNoFileAndGivesNoProject() {
        var refused = catchThrowable(() -> operations.prepare(Operations.DIAGNOSTICS_ALL, Map.of()));

        assertThat(refused)
                .isInstanceOf(GeneratorException.class)
                .hasMessage("The value project of the operation diagnostics-all must be given: "
                        + "the folder the call is made from is not known");
    }

    @Test
    void refusesAProjectThatIsNoTextOrNoAbsolutePath() {
        var number = catchThrowable(() -> operations.prepare(Operations.STATUS, Map.of("project", 1)));
        var relative = catchThrowable(() -> operations.prepare(Operations.STATUS, Map.of("project", "tree")));
        var empty = catchThrowable(() -> operations.prepare(Operations.STATUS, Map.of("project", "")));

        assertThat(number).hasMessage("The value project of the operation status must be a text");
        assertThat(relative).hasMessageStartingWith("The value project of the operation status must be an absolute");
        assertThat(empty).hasMessageStartingWith("The value project of the operation status must be an absolute");
    }

    @Test
    void refusesAFolderThatIsOfNoProjectRatherThanTakeItForTheLaunchedOne() {
        var refused = catchThrowable(() -> operations.prepare(Operations.STATUS, Map.of("project", "/elsewhere")));

        assertThat(refused)
                .isInstanceOf(GeneratorException.class)
                .hasMessage("The value project of the operation status must be an existing folder of a project this"
                        + " server reaches: a git clone or worktree, or the project the server was started in (only"
                        + " that one when GABIER_SOCKET is set)");
        assertThat(main.statusAsked).isFalse();
    }

    @Test
    void takesNoProjectForAnOperationThatNamesItsFiles() {
        var refused = catchThrowable(() -> operations.prepare(
                Operations.DIAGNOSTICS, Map.of("files", List.of(TREE + "/A.java"), "project", MAIN.toString())));

        assertThat(refused).hasMessage("The operation diagnostics takes no value named project");
    }

    @Test
    void refusesAnOperationOnFilesThatNamesNone() {
        var refused = catchThrowable(() -> operations.prepare(Operations.DIAGNOSTICS, Map.of("files", List.of())));

        assertThat(refused).hasMessage("The value files of the operation diagnostics must name at least one file");
        assertThat(main.asked).isEmpty();
    }

    @Test
    void refusesAnOperationWhoseOptionalFileIsNotGiven() {
        var optional = new Operation(
                "diagnostics",
                "the problems of a file",
                "",
                List.of(),
                List.of(new Parameter("file", Parameter.Type.PATH, false, "the file")));

        var refused = catchThrowable(() -> operations.prepare(optional, Map.of()));

        assertThat(refused).hasMessage("The value file of the operation diagnostics must name at least one file");
    }

    @Test
    void addsTheProjectToTheValuesOfAnOperationThatHasNoFileAlone() {
        assertThat(ProjectOperations.parametersOf(Operations.TEST))
                .extracting(Parameter::name)
                .containsExactly("classes", "timeout", "project");
        assertThat(ProjectOperations.parametersOf(Operations.RENAME)).isEqualTo(Operations.RENAME.parameters());
    }

    @Test
    void tellsTheStatusOfTheDaemonOfAProject() {
        var status = operations.statusOf(TREE);

        assertThat(status.project()).isEqualTo(Path.of("/work/tree"));
        assertThat(tree.statusAsked).isTrue();
        assertThat(main.statusAsked).isFalse();
    }

    /** The two projects: the main checkout the front end is launched in, and a worktree inside it. */
    private final class TwoProjects implements Projects {

        @Override
        public Path launched() {
            return MAIN;
        }

        @Override
        public Path projectOf(Path file) {
            return file.startsWith(TREE) ? TREE : MAIN;
        }

        @Override
        public Optional<Path> projectHolding(Path folder) {
            return folder.startsWith(MAIN) ? Optional.of(projectOf(folder)) : Optional.empty();
        }

        @Override
        public Daemon daemonOf(Path project) {
            return project.equals(TREE) ? tree : main;
        }
    }

    /** A daemon that answers an empty list of diagnostics, and its status when it is asked that. */
    private static final class TalkingDaemon implements Daemon {

        private final List<Map<String, String>> asked = new ArrayList<>();
        private boolean statusAsked;

        @Override
        public DaemonReply ask(String method, Map<String, String> params) {
            asked.add(params);

            return reply(new DiagnosedFiles(List.of()).toJson());
        }

        @Override
        public Following follow(String method, Map<String, String> params) {
            throw new UnsupportedOperationException();
        }

        @Override
        public DaemonReply askRunning(String method, boolean awaitEnd) {
            statusAsked = true;
            var status = new DaemonStatus("0.1", 4242, Duration.ofSeconds(1), Path.of("/work/tree"), JdtlsState.READY);

            return reply(status.toJson());
        }

        @SuppressWarnings("unchecked") // The answers of the tests are the JSON objects that the protocol types write.
        private static DaemonReply reply(String json) {
            return new DaemonReply((Map<String, @Nullable Object>) Json.parse(json));
        }

        @Override
        public DaemonStart askStarting(String method) {
            throw new UnsupportedOperationException();
        }

        @Override
        public DaemonReply statusAfter(Duration pause) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Notice noticeWhileWaiting() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Path socket() {
            throw new UnsupportedOperationException();
        }
    }
}

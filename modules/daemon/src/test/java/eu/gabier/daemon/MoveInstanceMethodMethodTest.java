package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.editing.application.MoveInstanceMethod;
import eu.gabier.editing.fixtures.FakeJavaLanguageServer;
import eu.gabier.editing.fixtures.MemberMoveScenarios;
import eu.gabier.editing.fixtures.Scenario;
import eu.gabier.editing.infrastructure.secondary.NioFileStore;
import eu.gabier.protocol.ChangedFiles;
import eu.gabier.protocol.RpcResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The method {@code move-instance-method} through the handler, against the fake language server scripted by the scenarios and the
 * real files of a temporary project: what is written, what is answered, and that a refusal writes nothing.
 */
class MoveInstanceMethodMethodTest {

    private static final Path SHOP = Path.of("src/main/java/demo/Shop.java");

    @TempDir
    Path project;

    private Path shop;

    private RequestHandler handler(Scenario scenario) throws IOException {
        scenario.writeProject(project);
        var move = new MoveInstanceMethod(new FakeJavaLanguageServer(project).scripted(scenario), new NioFileStore());
        shop = project.resolve(SHOP);

        return new RequestHandler(List.of(new MoveInstanceMethodMethod(move)));
    }

    private static String move(Path file, String line, String column, String target, String dryRun) {
        return """
            {"jsonrpc":"2.0","id":1,"method":"move-instance-method","params":\
            {"file":"%s","line":"%s","column":"%s","target":"%s","dryRun":"%s"}}\
            """.formatted(file, line, column, target, dryRun);
    }

    private static ChangedFiles changed(RequestHandler.Reply reply) {
        return ChangedFiles.of(((RpcResponse.Success) RpcResponse.parse(reply.line())).result());
    }

    private static RpcResponse.Failure refused(RequestHandler.Reply reply) {
        return (RpcResponse.Failure) RpcResponse.parse(reply.line());
    }

    @Test
    void isNamedAndTakesTheFileThePositionTheDestinationAndTheDryRun() {
        var method = new MoveInstanceMethodMethod(
                new MoveInstanceMethod(new FakeJavaLanguageServer(project), new NioFileStore()));

        assertThat(method.name()).isEqualTo("move-instance-method");
        assertThat(method.parameters()).containsExactlyInAnyOrder("file", "line", "column", "target", "dryRun");
    }

    @Test
    void movesTheMethodOnDiskAndAnswersTheFilesItChanged() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER);

        var answer = changed(handler.handle(move(shop, "9", "15", "tag", "false")));

        assertThat(Files.readString(shop)).doesNotContain("label");
        assertThat(answer.modified())
                .containsExactlyInAnyOrder(
                        shop,
                        project.resolve("src/main/java/demo/Tag.java"),
                        project.resolve("src/main/java/demo/app/Till.java"));
        assertThat(answer.created()).isEmpty();
        assertThat(answer.diff()).contains("--- " + shop);
    }

    @Test
    void aDryRunAnswersWhatWouldChangeAndWritesNothing() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER);
        var before = Files.readString(shop);

        var answer = changed(handler.handle(move(shop, "9", "15", "tag", "true")));

        assertThat(answer.diff()).contains("+    public int label(int count) {");
        assertThat(Files.readString(shop)).isEqualTo(before);
    }

    @Test
    void aRefusalOfTheServerIsItsProblemObject() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_TO_A_VARIABLE_THAT_CANNOT_TAKE_THE_METHOD);

        var failure = refused(handler.handle(move(shop, "9", "15", "count", "false")));

        assertThat(failure.problem().key()).isEqualTo("language-server-no-such-target");
        assertThat(failure.problem().parameters()).containsEntry("targets", "tag");
    }

    @Test
    void aBlankDestinationIsRefusedNamingTheParameter() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER);

        var failure = refused(handler.handle(move(shop, "9", "15", " ", "false")));

        assertThat(failure.problem().key()).isEqualTo("invalid-parameter");
        assertThat(failure.problem().parameters()).containsEntry("parameter", "target");
    }
}

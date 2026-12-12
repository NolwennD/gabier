package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.editing.application.MoveStaticMember;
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
 * The method {@code move-static-member} through the handler, against the fake language server scripted by the scenarios and the
 * real files of a temporary project: what is written, what is answered, and that a refusal writes nothing.
 */
class MoveStaticMemberMethodTest {

    private static final Path SHOP = Path.of("src/main/java/demo/Shop.java");

    @TempDir
    Path project;

    private Path shop;

    private RequestHandler handler(Scenario scenario) throws IOException {
        scenario.writeProject(project);
        var move = new MoveStaticMember(new FakeJavaLanguageServer(project).scripted(scenario), new NioFileStore());
        shop = project.resolve(SHOP);

        return new RequestHandler(List.of(new MoveStaticMemberMethod(move)));
    }

    private static String move(Path file, String line, String column, String type, String dryRun) {
        return """
            {"jsonrpc":"2.0","id":1,"method":"move-static-member","params":\
            {"file":"%s","line":"%s","column":"%s","type":"%s","dryRun":"%s"}}\
            """.formatted(file, line, column, type, dryRun);
    }

    private static ChangedFiles changed(RequestHandler.Reply reply) {
        return ChangedFiles.of(((RpcResponse.Success) RpcResponse.parse(reply.line())).result());
    }

    private static RpcResponse.Failure refused(RequestHandler.Reply reply) {
        return (RpcResponse.Failure) RpcResponse.parse(reply.line());
    }

    @Test
    void isNamedAndTakesTheFileThePositionTheDestinationAndTheDryRun() {
        var method = new MoveStaticMemberMethod(
                new MoveStaticMember(new FakeJavaLanguageServer(project), new NioFileStore()));

        assertThat(method.name()).isEqualTo("move-static-member");
        assertThat(method.parameters()).containsExactlyInAnyOrder("file", "line", "column", "type", "dryRun");
    }

    @Test
    void movesTheMemberOnDiskAndAnswersTheFilesItChanged() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_A_STATIC_METHOD);

        var answer = changed(handler.handle(move(shop, "5", "22", "demo.money.Taxes", "false")));

        assertThat(Files.readString(shop)).doesNotContain("gross");
        assertThat(answer.modified())
                .containsExactlyInAnyOrder(
                        shop,
                        project.resolve("src/main/java/demo/money/Taxes.java"),
                        project.resolve("src/main/java/demo/app/Till.java"));
        assertThat(answer.created()).isEmpty();
        assertThat(answer.diff()).contains("--- " + shop);
    }

    @Test
    void aDryRunAnswersWhatWouldChangeAndWritesNothing() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_A_STATIC_METHOD);
        var before = Files.readString(shop);

        var answer = changed(handler.handle(move(shop, "5", "22", "demo.money.Taxes", "true")));

        assertThat(answer.diff()).contains("+    public static int gross(int net) {");
        assertThat(Files.readString(shop)).isEqualTo(before);
    }

    @Test
    void aRefusalOfTheServerIsItsProblemObject() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_TO_A_CLASS_THAT_DOES_NOT_EXIST);

        var failure = refused(handler.handle(move(shop, "5", "22", "demo.money.Prices", "false")));

        assertThat(failure.problem().key()).isEqualTo("language-server-member-not-movable");
        assertThat(failure.problem().parameters()).containsEntry("reason", "the type cannot be found");
    }

    @Test
    void aBlankDestinationIsRefusedNamingTheParameter() throws IOException {
        var handler = handler(MemberMoveScenarios.MOVE_A_STATIC_METHOD);

        var failure = refused(handler.handle(move(shop, "5", "22", " ", "false")));

        assertThat(failure.problem().key()).isEqualTo("invalid-parameter");
        assertThat(failure.problem().parameters()).containsEntry("parameter", "type");
    }
}

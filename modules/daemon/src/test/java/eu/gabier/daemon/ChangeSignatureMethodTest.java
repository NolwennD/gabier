package eu.gabier.daemon;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.editing.application.ChangeSignature;
import eu.gabier.editing.fixtures.FakeJavaLanguageServer;
import eu.gabier.editing.fixtures.Scenario;
import eu.gabier.editing.fixtures.SignatureScenarios;
import eu.gabier.editing.infrastructure.secondary.NioFileStore;
import eu.gabier.protocol.ChangedFiles;
import eu.gabier.protocol.RpcResponse;
import eu.gabier.shared.error.domain.ErrorStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The method {@code change-signature} through the handler, against the fake language server scripted by the scenarios
 * and the real files of a temporary project: how the list of parameters is read, what is written, what is answered, and
 * that a refusal writes nothing.
 */
class ChangeSignatureMethodTest {

    private static final Path PRICING = Path.of("src/main/java/demo/Pricing.java");
    private static final Path CHECKOUT = Path.of("src/main/java/demo/app/Checkout.java");

    @TempDir
    Path project;

    private Path pricing;

    private RequestHandler handler(Scenario scenario) throws IOException {
        scenario.writeProject(project);
        var change = new ChangeSignature(new FakeJavaLanguageServer(project).scripted(scenario), new NioFileStore());
        pricing = project.resolve(PRICING);

        return new RequestHandler(List.of(new ChangeSignatureMethod(change)));
    }

    /** The request, the parameters as the text of JSON: a line break between two of them is written {@code \n}. */
    private static String change(Path file, String line, String column, String parameters, String dryRun) {
        return change(file, line, column, "", parameters, dryRun);
    }

    private static String change(
            Path file, String line, String column, String returnType, String parameters, String dryRun) {
        return """
            {"jsonrpc":"2.0","id":1,"method":"change-signature","params":\
            {"file":"%s","line":"%s","column":"%s","returnType":"%s","parameters":"%s","dryRun":"%s"}}\
            """.formatted(file, line, column, returnType, parameters, dryRun);
    }

    private static ChangedFiles changed(RequestHandler.Reply reply) {
        return ChangedFiles.of(((RpcResponse.Success) RpcResponse.parse(reply.line())).result());
    }

    private static RpcResponse.Failure refused(RequestHandler.Reply reply) {
        return (RpcResponse.Failure) RpcResponse.parse(reply.line());
    }

    @Test
    void isNamedAndTakesTheFileThePositionTheReturnTypeTheParametersAndTheDryRun() {
        var method =
                new ChangeSignatureMethod(new ChangeSignature(new FakeJavaLanguageServer(project), new NioFileStore()));

        assertThat(method.name()).isEqualTo("change-signature");
        assertThat(method.parameters())
                .containsExactlyInAnyOrder("file", "line", "column", "returnType", "parameters", "dryRun");
    }

    @Test
    void readsOneParameterToALineAndAnswersTheFilesItChanged() throws IOException {
        var handler = handler(SignatureScenarios.ADD_A_PARAMETER);

        var answer = changed(
                handler.handle(change(pricing, "3", "8", "quantity\\nunit\\ncurrency\\nint discount=0", "false")));

        assertThat(Files.readString(pricing))
                .contains("int price(int quantity, int unit, String currency, int discount);");
        assertThat(answer.modified())
                .containsExactlyInAnyOrder(
                        pricing, project.resolve(CHECKOUT), project.resolve("src/main/java/demo/FlatPricing.java"));
        assertThat(answer.created()).isEmpty();
        assertThat(answer.diff()).contains("--- " + pricing);
    }

    @Test
    void aDryRunAnswersWhatWouldChangeAndWritesNothing() throws IOException {
        var handler = handler(SignatureScenarios.REORDER_PARAMETERS);
        var before = Files.readString(pricing);

        var answer = changed(handler.handle(change(pricing, "3", "8", "unit\\nquantity\\ncurrency", "true")));

        assertThat(answer.diff()).contains("+    int price(int unit, int quantity, String currency);");
        assertThat(Files.readString(pricing)).isEqualTo(before);
    }

    @Test
    void readsAnEmptyTextAsNoParameterAtAll() throws IOException {
        var handler = handler(new Scenario(
                "leaves-no-parameter",
                SignatureScenarios.REMOVE_A_PARAMETER.files(),
                new Scenario.Request.ChangeSignature(PRICING, new eu.gabier.editing.domain.Position(3, 8), List.of()),
                SignatureScenarios.REMOVE_A_PARAMETER.answer()));

        var answer = changed(handler.handle(change(pricing, "3", "8", "", "true")));

        assertThat(answer.modified()).contains(pricing);
    }

    @Test
    void readsANewReturnTypeAndAKeptParameterWithANewTypeAndAnEmptyReturnTypeAsTheOneItHas() throws IOException {
        var handler = handler(SignatureScenarios.CHANGE_THE_RETURN_TYPE_AND_THE_TYPE_OF_A_PARAMETER);

        var answer = changed(handler.handle(
                change(pricing, "3", "8", " Integer ", "quantity\\nunit\\nCharSequence currency", "false")));

        assertThat(Files.readString(pricing)).contains("Integer price(int quantity, int unit, CharSequence currency);");
        assertThat(answer.modified()).contains(pricing);
    }

    @Test
    void aWordThatIsNoParameterIsRefusedWithItsProblemObjectBeforeTheServerIsAsked() throws IOException {
        var handler = handler(SignatureScenarios.ADD_A_PARAMETER);
        var before = Files.readString(pricing);

        var failure = refused(handler.handle(change(pricing, "3", "8", "quantity\\ndiscount=0", "false")));

        assertThat(failure.problem().key()).isEqualTo("editing-not-a-parameter");
        assertThat(failure.problem().category()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(failure.problem().parameters()).containsEntry("parameter", "discount=0");
        assertThat(Files.readString(pricing)).isEqualTo(before);
    }

    @Test
    void aRefusalOfTheServerIsItsProblemObject() throws IOException {
        var handler = handler(SignatureScenarios.KEEP_A_PARAMETER_THE_METHOD_DOES_NOT_HAVE);

        var failure = refused(handler.handle(change(pricing, "3", "8", "quantity\\nprice", "false")));

        assertThat(failure.problem().key()).isEqualTo("language-server-no-such-parameter");
        assertThat(failure.problem().parameters())
                .containsEntry("name", "price")
                .containsEntry("parameters", "quantity, unit, currency");
    }

    @Test
    void aPositionThatIsNotANumberIsRefusedNamingTheParameter() throws IOException {
        var handler = handler(SignatureScenarios.ADD_A_PARAMETER);

        var failure = refused(handler.handle(change(pricing, "3", "eight", "unit", "false")));

        assertThat(failure.problem().key()).isEqualTo("invalid-parameter");
        assertThat(failure.problem().parameters()).containsEntry("parameter", "column");
    }
}

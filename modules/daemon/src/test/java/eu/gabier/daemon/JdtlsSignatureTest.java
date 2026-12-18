package eu.gabier.daemon;

import static eu.gabier.daemon.FakeOnlyReasons.INTERRUPTED_WHILE_WAITING;
import static eu.gabier.daemon.FakeOnlyReasons.JDTLS_FAILS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.gson.Gson;
import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.FileChange;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.LanguageServerException;
import eu.gabier.editing.domain.NewSignature;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.SignatureParameter;
import eu.gabier.editing.domain.SourceText;
import eu.gabier.editing.fixtures.FakeOnly;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import org.eclipse.lsp4j.MessageType;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.TextDocumentEdit;
import org.eclipse.lsp4j.TextEdit;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.lsp4j.WorkspaceEdit;
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException;
import org.eclipse.lsp4j.jsonrpc.messages.Either;
import org.eclipse.lsp4j.jsonrpc.messages.ResponseError;
import org.eclipse.lsp4j.jsonrpc.messages.ResponseErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code changeSignature} of the jdtls adapter against {@link FakeJdtls}: what it asks of jdtls
 * ({@code java/getChangeSignatureInfo}, then {@code java/getRefactorEdit} with the command {@code changeSignature}), how
 * the new signature becomes the arguments of jdtls, and what it makes of an answer with no edit.
 */
@ExtendWith(FakeOnlyGuard.class)
class JdtlsSignatureTest {

    private static final Duration LONG = Duration.ofSeconds(30);
    private static final Duration QUIET = Duration.ofMillis(300);
    private static final String PRICING = """
        package demo;

        public interface Pricing {
            int price(int quantity, int unit);
        }
        """;
    private static final Position NAME = new Position(3, 8);
    private static final List<SignatureParameter> REORDERED =
            List.of(new SignatureParameter.Kept("unit"), new SignatureParameter.Kept("quantity"));
    private static final List<JdtlsServer.MethodException> THROWN =
            List.of(new JdtlsServer.MethodException("java.io.IOException", "=demo/handle"));

    @TempDir
    Path root;

    private final FakeJdtls fake = new FakeJdtls();
    private final List<String> log = new CopyOnWriteArrayList<>();
    private Path pricing;

    @BeforeEach
    void writeTheProject() throws IOException {
        root = root.toRealPath();
        pricing = root.resolve("src/main/java/demo/Pricing.java");
        Files.createDirectories(pricing.getParent());
        Files.writeString(pricing, PRICING);
        fake.listsProjects(root.toUri().toString());
    }

    @AfterEach
    void leaveNothingBehind() throws Exception {
        Thread.interrupted();
        fake.close();
        if (fake.data() != null && Files.exists(fake.data())) {
            try (Stream<Path> files = Files.walk(fake.data())) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    private JdtlsLanguageServer start() {
        var settings = new JdtlsSettings(
                root, List.of(root), LONG, Duration.ofMillis(20), Duration.ofSeconds(5), JdtlsWorkspace.temporary());
        var server = JdtlsLanguageServer.start(fake, settings, QUIET, log::add);
        fake.initializeParams();
        return server;
    }

    private JdtlsLanguageServer started() throws Exception {
        var server = start();
        server.awaitStarted();
        return server;
    }

    private static org.eclipse.lsp4j.Position at(int line, int column) {
        return new org.eclipse.lsp4j.Position(line, column);
    }

    /** The signature of {@code price} as jdtls describes it. */
    private static CompletableFuture<JdtlsServer.SignatureInfo> signature() {
        return CompletableFuture.completedFuture(new JdtlsServer.SignatureInfo(
                "=demo/price",
                "public",
                "int",
                "price",
                List.of(
                        new JdtlsServer.MethodParameter("int", "quantity", "", 0),
                        new JdtlsServer.MethodParameter("int", "unit", "", 1)),
                THROWN,
                null));
    }

    private static CompletableFuture<JdtlsServer.SignatureInfo> notChanged(String reason) {
        return CompletableFuture.completedFuture(
                new JdtlsServer.SignatureInfo(null, null, null, null, null, null, reason));
    }

    private CompletableFuture<JdtlsServer.RefactorEdit> changes() {
        var edit = new TextDocumentEdit(
                new VersionedTextDocumentIdentifier(pricing.toUri().toString(), null),
                List.of(Either.forLeft(new TextEdit(new Range(at(3, 14), at(3, 36)), "int unit, int quantity"))));

        return CompletableFuture.completedFuture(
                new JdtlsServer.RefactorEdit(new WorkspaceEdit(List.of(Either.forLeft(edit))), null, null));
    }

    private static CompletableFuture<JdtlsServer.RefactorEdit> noEdit(String message) {
        return CompletableFuture.completedFuture(new JdtlsServer.RefactorEdit(null, null, message));
    }

    private static <T> CompletableFuture<T> nothing() {
        return CompletableFuture.completedFuture(null);
    }

    private void assertRefused(JdtlsLanguageServer server, List<SignatureParameter> parameters, String reason) {
        assertThatThrownBy(() -> server.changeSignature(pricing, NAME, new NewSignature(parameters)))
                .isInstanceOfSatisfying(LanguageServerException.class, refusal -> {
                    assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE);
                    assertThat(refusal.parameters())
                            .containsEntry("file", pricing.toString())
                            .containsEntry("line", "3")
                            .containsEntry("column", "8");
                    assertThat(refusal.parameters().get("reason")).isEqualTo(reason);
                });
    }

    @Test
    void asksJdtlsForTheSignatureAtThePositionThenForTheEditWithTheWholeNewList() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(changes());

        try (var server = started()) {
            server.changeSignature(
                    pricing,
                    NAME,
                    new NewSignature(List.of(
                            new SignatureParameter.Kept("unit"),
                            new SignatureParameter.Added("long", "discount", "0L"))));

            assertThat(fake.signatureInfoRequests()).hasSize(1);
            var asked = fake.signatureInfoRequests().getFirst();
            assertThat(asked.getTextDocument().getUri())
                    .isEqualTo(pricing.toUri().toString());
            assertThat(asked.getRange()).isEqualTo(new Range(at(3, 8), at(3, 8)));
            var request = fake.refactorEditRequests().getFirst();
            assertThat(request.command()).isEqualTo("changeSignature");
            assertThat(request.context()).isEqualTo(asked);
            // What arrives is JSON: the records are compared as JSON trees.
            var gson = new Gson();
            assertThat(gson.toJsonTree(request.commandArguments()))
                    .isEqualTo(gson.toJsonTree(List.of(
                            "=demo/price",
                            false,
                            "price",
                            "public",
                            "int",
                            List.of(
                                    new JdtlsServer.MethodParameter("int", "unit", "", 1),
                                    new JdtlsServer.MethodParameter("long", "discount", "0L", -1)),
                            THROWN,
                            false)));
        }
    }

    @Test
    void sendsTheNewReturnTypeAndTheNewTypeOfAKeptParameterAtItsPlaceInTheMethod() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(changes());

        try (var server = started()) {
            server.changeSignature(
                    pricing,
                    NAME,
                    new NewSignature(
                            "long",
                            List.of(
                                    new SignatureParameter.Retyped("java.math.BigDecimal", "unit"),
                                    new SignatureParameter.Kept("quantity"))));

            var gson = new Gson();
            assertThat(gson.toJsonTree(fake.refactorEditRequests().getFirst().commandArguments()))
                    .isEqualTo(gson.toJsonTree(List.of(
                            "=demo/price",
                            false,
                            "price",
                            "public",
                            "long",
                            List.of(
                                    new JdtlsServer.MethodParameter("java.math.BigDecimal", "unit", "", 1),
                                    new JdtlsServer.MethodParameter("int", "quantity", "", 0)),
                            THROWN,
                            false)));
        }
    }

    @Test
    void refusesToGiveAnotherTypeToAParameterTheMethodDoesNotHave() throws Exception {
        fake.signatureInfoAnswers(signature());

        try (var server = started()) {
            assertThatThrownBy(() -> server.changeSignature(
                            pricing, NAME, new NewSignature(List.of(new SignatureParameter.Retyped("long", "price")))))
                    .isInstanceOfSatisfying(LanguageServerException.class, refusal -> {
                        assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_PARAMETER);
                        assertThat(refusal.parameters())
                                .containsEntry("name", "price")
                                .containsEntry("parameters", "quantity, unit");
                    });
            assertThat(fake.refactorEditRequests()).isEmpty();
        }
    }

    @Test
    void answersTheEditsOfJdtlsAndWritesNothing() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(changes());

        try (var server = started()) {
            ChangeSet changed = server.changeSignature(pricing, NAME, new NewSignature(REORDERED));

            assertThat(changed.changes()).singleElement().isInstanceOfSatisfying(FileChange.EditFile.class, edit -> {
                assertThat(edit.file()).isEqualTo(pricing);
                assertThat(SourceText.edited(pricing, PRICING, edit.edits()))
                        .contains("int price(int unit, int quantity);");
            });
            assertThat(pricing).hasContent(PRICING);
        }
    }

    @Test
    void refusesAPositionThatIsInNoMethodDeclarationWithoutAskingForAnEdit() throws Exception {
        fake.signatureInfoAnswers(nothing());

        try (var server = started()) {
            assertRefused(server, REORDERED, null);
            assertThat(fake.refactorEditRequests()).isEmpty();
        }
    }

    @Test
    void relaysWhyJdtlsDoesNotChangeTheMethod() throws Exception {
        fake.signatureInfoAnswers(notChanged("Cannot change signature.The selected method overrides another."));

        try (var server = started()) {
            assertRefused(server, REORDERED, "Cannot change signature.The selected method overrides another.");
            assertThat(fake.refactorEditRequests()).isEmpty();
        }
    }

    @Test
    void refusesADeclinedRequestForTheSignature() throws Exception {
        fake.signatureInfoAnswers(CompletableFuture.failedFuture(
                new ResponseErrorException(new ResponseError(ResponseErrorCode.InvalidRequest, "no", null))));

        try (var server = started()) {
            assertRefused(server, REORDERED, null);
        }
    }

    @Test
    void refusesToKeepAParameterTheMethodDoesNotHave() throws Exception {
        fake.signatureInfoAnswers(signature());

        try (var server = started()) {
            assertThatThrownBy(() -> server.changeSignature(
                            pricing, NAME, new NewSignature(List.of(new SignatureParameter.Kept("price")))))
                    .isInstanceOfSatisfying(LanguageServerException.class, refusal -> {
                        assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_PARAMETER);
                        assertThat(refusal.parameters())
                                .containsEntry("name", "price")
                                .containsEntry("parameters", "quantity, unit");
                    });
            assertThat(fake.refactorEditRequests()).isEmpty();
        }
    }

    @Test
    void relaysTheErrorJdtlsShowsWhenItAnswersNoEdit() throws Exception {
        fake.signatureInfoAnswers(signature())
                .showsOnRefactorEdit(MessageType.Error, "Method signature and return type are unchanged.")
                .refactorEditAnswers(nothing());

        try (var server = started()) {
            assertRefused(server, REORDERED, "Method signature and return type are unchanged.");
        }
    }

    @Test
    void doesNotTakeAnErrorShownBeforeTheRequestForTheEditAsItsReason() throws Exception {
        fake.showsOnSignatureInfo(MessageType.Error, "something else")
                .signatureInfoAnswers(signature())
                .refactorEditAnswers(nothing());

        try (var server = started()) {
            assertRefused(server, REORDERED, null);
        }
    }

    @Test
    void relaysTheMessageOfAnAnswerWithNoEdit() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(noEdit("not there"));

        try (var server = started()) {
            assertRefused(server, REORDERED, "not there");
        }
    }

    @Test
    void refusesAnEditThatChangesNothing() throws Exception {
        fake.signatureInfoAnswers(signature())
                .refactorEditAnswers(CompletableFuture.completedFuture(
                        new JdtlsServer.RefactorEdit(new WorkspaceEdit(List.of()), null, null)));

        try (var server = started()) {
            assertRefused(server, REORDERED, null);
        }
    }

    @Test
    void doesNotBlameThePositionWhenJdtlsFoundTheMethodAndGivesNeitherAnEditNorAReason() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(nothing());

        try (var server = started()) {
            assertThatThrownBy(() -> server.changeSignature(pricing, NAME, new NewSignature(REORDERED)))
                    .hasMessage(LanguageServerException.signatureLeftUnchanged(pricing, NAME)
                            .getMessage());
        }
    }

    @Test
    void refusesAFileOutsideTheProjectWithoutAskingJdtls() throws Exception {
        try (var server = started()) {
            assertThatThrownBy(() -> server.changeSignature(
                            root.resolve("../Elsewhere.java"), NAME, new NewSignature(REORDERED)))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal ->
                                    assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));
            assertThat(fake.signatureInfoRequests()).isEmpty();
        }
    }

    @Test
    void refusesAsNotReadyWhileJdtlsIsStillImporting() throws Exception {
        fake.neverAnswersInitialize();

        try (var server = start()) {
            assertThatThrownBy(() -> server.changeSignature(pricing, NAME, new NewSignature(REORDERED)))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal -> assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NOT_READY));
            assertThat(fake.signatureInfoRequests()).isEmpty();
        }
    }

    @FakeOnly(reason = JDTLS_FAILS)
    @Test
    void saysWhatWentWrongWhenJdtlsFailsInsteadOfDeclining() throws Exception {
        fake.signatureInfoAnswers(CompletableFuture.failedFuture(new IllegalStateException("the model is broken")));

        try (var server = started()) {
            assertThatThrownBy(() -> server.changeSignature(pricing, NAME, new NewSignature(REORDERED)))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal -> assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.REQUEST_FAILED));
        }
    }

    @FakeOnly(reason = INTERRUPTED_WHILE_WAITING)
    @Test
    void keepsTheInterruptionOfTheThreadThatWaits() throws Exception {
        fake.signatureInfoAnswers(signature()).refactorEditAnswers(changes());

        try (var server = started()) {
            Thread.currentThread().interrupt();

            assertThatThrownBy(() -> server.changeSignature(pricing, NAME, new NewSignature(REORDERED)))
                    .isInstanceOf(JdtlsException.class)
                    .hasMessageContaining(
                            "Interrupted while waiting for the change of the signature at Position[line=3, column=8]");
            assertThat(Thread.interrupted()).isTrue();
        }
    }
}

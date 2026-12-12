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
import eu.gabier.editing.domain.Position;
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
 * {@code moveStaticMember} and {@code moveInstanceMethod} of the jdtls adapter against {@link FakeJdtls}: what they ask
 * of jdtls ({@code java/move} with the move kinds {@code moveStaticMember} and {@code moveInstanceMethod}, the second
 * after {@code java/getMoveDestinations}) and what they make of an answer with no edit.
 */
@ExtendWith(FakeOnlyGuard.class)
class JdtlsMemberMoveTest {

    private static final Duration LONG = Duration.ofSeconds(30);
    private static final Duration QUIET = Duration.ofMillis(300);
    private static final String SHOP = """
        package demo;

        public class Shop {
            public static int gross(int net) {
                return net;
            }
        }
        """;
    private static final Position NAME = new Position(3, 22);
    private static final JdtlsServer.MoveTarget PARAMETER =
            new JdtlsServer.MoveTarget("Lshop#tag", "tag", "Tag", false, false);
    private static final JdtlsServer.MoveTarget FIELD =
            new JdtlsServer.MoveTarget("Lshop;.tag", "tag", "Tag", true, false);
    private static final JdtlsServer.MoveTarget TILL =
            new JdtlsServer.MoveTarget("Lshop;.till", "till", "Till", true, false);

    @TempDir
    Path root;

    private final FakeJdtls fake = new FakeJdtls();
    private final List<String> log = new CopyOnWriteArrayList<>();
    private Path shop;

    @BeforeEach
    void writeTheProject() throws IOException {
        root = root.toRealPath();
        shop = root.resolve("src/main/java/demo/Shop.java");
        Files.createDirectories(shop.getParent());
        Files.writeString(shop, SHOP);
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

    private CompletableFuture<JdtlsServer.RefactorEdit> moves() {
        var edit = new TextDocumentEdit(
                new VersionedTextDocumentIdentifier(shop.toUri().toString(), null),
                List.of(Either.forLeft(new TextEdit(new Range(at(3, 0), at(6, 0)), ""))));

        return CompletableFuture.completedFuture(
                new JdtlsServer.RefactorEdit(new WorkspaceEdit(List.of(Either.forLeft(edit))), null, null));
    }

    private static CompletableFuture<JdtlsServer.RefactorEdit> noEdit(String message) {
        return CompletableFuture.completedFuture(new JdtlsServer.RefactorEdit(null, null, message));
    }

    private static CompletableFuture<JdtlsServer.MoveDestinations> destinations(JdtlsServer.MoveTarget... targets) {
        return CompletableFuture.completedFuture(new JdtlsServer.MoveDestinations(null, List.of(targets)));
    }

    private static <T> CompletableFuture<T> nothing() {
        return CompletableFuture.completedFuture(null);
    }

    private static <T> CompletableFuture<T> declined() {
        return CompletableFuture.failedFuture(
                new ResponseErrorException(new ResponseError(ResponseErrorCode.InvalidRequest, "no", null)));
    }

    private void assertNotMovable(Runnable move, String reason) {
        assertThatThrownBy(move::run).isInstanceOfSatisfying(LanguageServerException.class, refusal -> {
            assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.MEMBER_NOT_MOVABLE);
            assertThat(refusal.parameters())
                    .containsEntry("file", shop.toString())
                    .containsEntry("line", "3")
                    .containsEntry("column", "22");
            assertThat(refusal.parameters().get("reason")).isEqualTo(reason);
        });
    }

    @Test
    void asksJdtlsToMoveTheStaticMemberAtThePositionToTheTypeNamed() throws Exception {
        fake.moveAnswers(moves());

        try (var server = started()) {
            ChangeSet changes = server.moveStaticMember(shop, NAME, "demo.money.Taxes");

            var request = fake.moveRequests().getFirst();
            assertThat(request.moveKind()).isEqualTo("moveStaticMember");
            assertThat(request.destination()).isEqualTo("demo.money.Taxes");
            assertThat(request.updateReferences()).isTrue();
            assertThat(request.params().getTextDocument().getUri())
                    .isEqualTo(shop.toUri().toString());
            assertThat(request.params().getRange()).isEqualTo(new Range(at(3, 22), at(3, 22)));
            assertThat(changes.changes()).singleElement().isInstanceOfSatisfying(FileChange.EditFile.class, edit -> {
                assertThat(SourceText.edited(shop, SHOP, edit.edits()))
                        .isEqualTo("package demo;\n\npublic class Shop {\n}\n");
            });
            assertThat(shop).hasContent(SHOP);
        }
    }

    @Test
    void asksWhereTheMethodCanGoThenMovesItToTheVariableOfTheNameAParameterBeforeAField() throws Exception {
        fake.destinationsAnswers(destinations(TILL, PARAMETER, FIELD)).moveAnswers(moves());

        try (var server = started()) {
            server.moveInstanceMethod(shop, NAME, "tag");

            var asked = fake.destinationsRequests().getFirst();
            assertThat(asked.moveKind()).isEqualTo("moveInstanceMethod");
            assertThat(asked.params().getRange()).isEqualTo(new Range(at(3, 22), at(3, 22)));
            var request = fake.moveRequests().getFirst();
            assertThat(request.moveKind()).isEqualTo("moveInstanceMethod");
            assertThat(request.params()).isEqualTo(asked.params());
            // What arrives is JSON: the record is compared as a JSON tree.
            var gson = new Gson();
            assertThat(gson.toJsonTree(request.destination())).isEqualTo(gson.toJsonTree(PARAMETER));
        }
    }

    @Test
    void refusesAMemberJdtlsDoesNotMoveWithItsMessage() throws Exception {
        fake.moveAnswers(noEdit("Failed to move static member. Reason:\nDestination type 'a.B' cannot be found"));

        try (var server = started()) {
            assertNotMovable(
                    () -> server.moveStaticMember(shop, NAME, "a.B"),
                    "Failed to move static member. Reason:\nDestination type 'a.B' cannot be found");
        }
    }

    @Test
    void refusesAStaticMoveJdtlsAnswersNothingToWithNoReason() throws Exception {
        fake.moveAnswers(nothing());

        try (var server = started()) {
            assertNotMovable(() -> server.moveStaticMember(shop, NAME, "a.B"), null);
        }
    }

    @Test
    void refusesAStaticMoveJdtlsDeclines() throws Exception {
        fake.moveAnswers(declined());

        try (var server = started()) {
            assertNotMovable(() -> server.moveStaticMember(shop, NAME, "a.B"), null);
        }
    }

    @Test
    void refusesAnEditThatChangesNothing() throws Exception {
        fake.moveAnswers(CompletableFuture.completedFuture(
                new JdtlsServer.RefactorEdit(new WorkspaceEdit(List.of()), null, null)));

        try (var server = started()) {
            assertNotMovable(() -> server.moveStaticMember(shop, NAME, "a.B"), null);
        }
    }

    @Test
    void relaysWhyJdtlsOffersNoDestinationAndAsksForNoMove() throws Exception {
        fake.destinationsAnswers(CompletableFuture.completedFuture(
                new JdtlsServer.MoveDestinations("This refactoring cannot be used to move static methods.", null)));

        try (var server = started()) {
            assertNotMovable(
                    () -> server.moveInstanceMethod(shop, NAME, "tag"),
                    "This refactoring cannot be used to move static methods.");
            assertThat(fake.moveRequests()).isEmpty();
        }
    }

    @Test
    void refusesWhenJdtlsAnswersNothingOfTheDestinations() throws Exception {
        fake.destinationsAnswers(nothing());

        try (var server = started()) {
            assertNotMovable(() -> server.moveInstanceMethod(shop, NAME, "tag"), null);
            assertThat(fake.moveRequests()).isEmpty();
        }
    }

    @Test
    void refusesAVariableThatIsNoDestinationAndNamesThoseThatAre() throws Exception {
        fake.destinationsAnswers(destinations(PARAMETER, TILL));

        try (var server = started()) {
            assertThatThrownBy(() -> server.moveInstanceMethod(shop, NAME, "net"))
                    .isInstanceOfSatisfying(LanguageServerException.class, refusal -> {
                        assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_TARGET);
                        assertThat(refusal.parameters())
                                .containsEntry("name", "net")
                                .containsEntry("targets", "tag, till");
                    });
            assertThat(fake.moveRequests()).isEmpty();
        }
    }

    @Test
    void refusesAMethodJdtlsDoesNotMoveOnceAsked() throws Exception {
        fake.destinationsAnswers(destinations(PARAMETER)).moveAnswers(noEdit("cannot"));

        try (var server = started()) {
            assertNotMovable(() -> server.moveInstanceMethod(shop, NAME, "tag"), "cannot");
        }
    }

    @Test
    void refusesAFileOutsideTheProjectWithoutAskingJdtls() throws Exception {
        try (var server = started()) {
            Path outside = root.resolve("../Elsewhere.java");

            assertThatThrownBy(() -> server.moveStaticMember(outside, NAME, "a.B"))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal ->
                                    assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));
            assertThatThrownBy(() -> server.moveInstanceMethod(outside, NAME, "tag"))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal ->
                                    assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));
            assertThat(fake.moveRequests()).isEmpty();
            assertThat(fake.destinationsRequests()).isEmpty();
        }
    }

    @Test
    void refusesAsNotReadyWhileJdtlsIsStillImporting() throws Exception {
        fake.neverAnswersInitialize();

        try (var server = start()) {
            assertThatThrownBy(() -> server.moveStaticMember(shop, NAME, "a.B"))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal -> assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NOT_READY));
            assertThatThrownBy(() -> server.moveInstanceMethod(shop, NAME, "tag"))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal -> assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.NOT_READY));
        }
    }

    @FakeOnly(reason = JDTLS_FAILS)
    @Test
    void saysWhatWentWrongWhenJdtlsFailsInsteadOfDeclining() throws Exception {
        fake.moveAnswers(CompletableFuture.failedFuture(new IllegalStateException("the model is broken")));

        try (var server = started()) {
            assertThatThrownBy(() -> server.moveStaticMember(shop, NAME, "a.B"))
                    .isInstanceOfSatisfying(
                            LanguageServerException.class,
                            refusal -> assertThat(refusal.key()).isEqualTo(LanguageServerErrorKey.REQUEST_FAILED));
        }
    }

    @FakeOnly(reason = INTERRUPTED_WHILE_WAITING)
    @Test
    void keepsTheInterruptionOfTheThreadThatWaitsForAStaticMove() throws Exception {
        fake.moveAnswers(moves());

        try (var server = started()) {
            Thread.currentThread().interrupt();

            assertThatThrownBy(() -> server.moveStaticMember(shop, NAME, "a.B"))
                    .isInstanceOf(JdtlsException.class)
                    .hasMessageContaining(
                            "Interrupted while waiting for the move of the member at Position[line=3, column=22]");
            assertThat(Thread.interrupted()).isTrue();
        }
    }

    @FakeOnly(reason = INTERRUPTED_WHILE_WAITING)
    @Test
    void keepsTheInterruptionOfTheThreadThatWaitsForAnInstanceMove() throws Exception {
        fake.destinationsAnswers(destinations(PARAMETER)).moveAnswers(moves());

        try (var server = started()) {
            Thread.currentThread().interrupt();

            assertThatThrownBy(() -> server.moveInstanceMethod(shop, NAME, "tag"))
                    .isInstanceOf(JdtlsException.class)
                    .hasMessageContaining("Interrupted while waiting for the move of the method");
            assertThat(Thread.interrupted()).isTrue();
        }
    }
}

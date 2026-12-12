package eu.gabier.editing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import eu.gabier.editing.domain.ChangeReport;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.LanguageServerException;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.fixtures.FakeJavaLanguageServer;
import eu.gabier.editing.fixtures.MemberMoveScenarios;
import eu.gabier.editing.fixtures.Scenario;
import eu.gabier.editing.fixtures.Scenario.Request;
import eu.gabier.editing.infrastructure.secondary.NioFileStore;
import eu.gabier.shared.error.domain.MissingMandatoryValueException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code MoveStaticMember} and {@code MoveInstanceMethod} against the fake scripted by their scenarios. */
class MoveMemberTest {

    private static final String SHOP = "src/main/java/demo/Shop.java";
    private static final String TAG = "src/main/java/demo/Tag.java";
    private static final String TAXES = "src/main/java/demo/money/Taxes.java";
    private static final String TILL = "src/main/java/demo/app/Till.java";

    @TempDir
    Path root;

    private FakeJavaLanguageServer server;

    /** Writes the project of the scenario and scripts the fake with it; gives its request, in the root. */
    private Request project(Scenario scenario) throws IOException {
        server = new FakeJavaLanguageServer(root);
        scenario.writeProject(root);
        server.scripted(scenario);

        return scenario.request().resolvedIn(root);
    }

    private String text(String relative) throws IOException {
        return Files.readString(root.resolve(relative));
    }

    /** The text of every file under the root: what "nothing was written" means. */
    private Map<Path, String> snapshot() throws IOException {
        Map<Path, String> snapshot = new TreeMap<>();
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                snapshot.put(path, Files.readString(path));
            }
        }

        return snapshot;
    }

    private MoveStaticMember staticMove() {
        return new MoveStaticMember(server, new NioFileStore());
    }

    private MoveInstanceMethod instanceMove() {
        return new MoveInstanceMethod(server, new NioFileStore());
    }

    @Test
    void movesAStaticMethodToTheClassAndItsCallsAndImportsFollow() throws IOException {
        var request = (Request.MoveStaticMember) project(MemberMoveScenarios.MOVE_A_STATIC_METHOD);

        ChangeReport report = staticMove().apply(request.file(), request.position(), request.type());

        assertThat(text(SHOP)).doesNotContain("gross");
        assertThat(text(TAXES)).contains("public static int gross(int net) {").contains("import demo.Shop;");
        assertThat(text(TILL))
                .contains("import demo.money.Taxes;")
                .contains("return Taxes.gross(10) + Shop.RATE")
                .doesNotContain("import static");
        assertThat(report.modified())
                .containsExactlyInAnyOrder(root.resolve(SHOP), root.resolve(TAXES), root.resolve(TILL));
        assertThat(server.asked()).containsExactly(request);
    }

    @Test
    void movesAConstantAndWhatReadsItNamesItsNewClass() throws IOException {
        var request = (Request.MoveStaticMember) project(MemberMoveScenarios.MOVE_A_CONSTANT);

        staticMove().apply(request.file(), request.position(), request.type());

        assertThat(text(TAXES)).contains("public static final int RATE = 20;");
        assertThat(text(SHOP)).contains("net * Taxes.RATE").doesNotContain("static final");
        assertThat(text(TILL)).contains("Taxes.RATE");
    }

    @Test
    void movesAnInstanceMethodToTheTypeOfAParameterAndTheCallGoesThroughIt() throws IOException {
        var request = (Request.MoveInstanceMethod) project(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER);

        instanceMove().apply(request.file(), request.position(), request.target());

        assertThat(text(SHOP)).doesNotContain("label");
        assertThat(text(TAG)).contains("public int label(int count) {\n        return width() + count;");
        assertThat(text(TILL)).contains("new Tag().label(2)");
        assertThat(server.asked()).containsExactly(request);
    }

    @Test
    void movesAnInstanceMethodToTheTypeOfAFieldAndTheCallGoesThroughIt() throws IOException {
        var request = (Request.MoveInstanceMethod) project(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_FIELD);

        instanceMove().apply(request.file(), request.position(), request.target());

        assertThat(text(SHOP)).doesNotContain("size").contains("public final Tag tag = new Tag();");
        assertThat(text(TAG)).contains("public int size(int count) {\n        return width() * count;");
        assertThat(text(TILL)).contains("return shop.tag.size(1);");
    }

    @Test
    void movesAStaticNestedTypeAndWhatNamesItFollows() throws IOException {
        var request = (Request.MoveStaticMember) project(MemberMoveScenarios.MOVE_A_STATIC_NESTED_TYPE);

        staticMove().apply(request.file(), request.position(), request.type());

        assertThat(text(SHOP)).doesNotContain("class Line");
        assertThat(text(TAXES)).contains("    public static class Line {");
        assertThat(text(TILL)).contains("import demo.money.Taxes;").contains("new Taxes.Line().total(1)");
    }

    @Test
    void writesNothingOnADryRunAndGivesTheSameReportAsTheRealRun() throws IOException {
        var request = (Request.MoveStaticMember) project(MemberMoveScenarios.MOVE_A_STATIC_METHOD);
        Map<Path, String> before = snapshot();

        ChangeReport planned = staticMove().dryRun(request.file(), request.position(), request.type());

        assertThat(snapshot()).isEqualTo(before);
        assertThat(planned.diff()).contains("+    public static int gross(int net) {");
        assertThat(staticMove().apply(request.file(), request.position(), request.type()))
                .isEqualTo(planned);
    }

    @Test
    void writesNothingOnADryRunOfAnInstanceMethod() throws IOException {
        var request = (Request.MoveInstanceMethod) project(MemberMoveScenarios.MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER);
        Map<Path, String> before = snapshot();

        ChangeReport planned = instanceMove().dryRun(request.file(), request.position(), request.target());

        assertThat(snapshot()).isEqualTo(before);
        assertThat(planned.diff()).contains("+    public int label(int count) {");
    }

    @Test
    void reportsARefusalOfTheServerAndWritesNothing() throws IOException {
        var request = (Request.MoveStaticMember) project(MemberMoveScenarios.MOVE_TO_A_CLASS_THAT_DOES_NOT_EXIST);
        Map<Path, String> before = snapshot();

        assertThatExceptionOfType(LanguageServerException.class)
                .isThrownBy(() -> staticMove().apply(request.file(), request.position(), request.type()))
                .satisfies(refused -> assertThat(refused.key()).isEqualTo(LanguageServerErrorKey.MEMBER_NOT_MOVABLE));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void reportsAVariableThatCannotTakeTheMethodAndNamesThoseThatCan() throws IOException {
        var request = (Request.MoveInstanceMethod)
                project(MemberMoveScenarios.MOVE_TO_A_VARIABLE_THAT_CANNOT_TAKE_THE_METHOD);

        assertThatExceptionOfType(LanguageServerException.class)
                .isThrownBy(() -> instanceMove().apply(request.file(), request.position(), request.target()))
                .withMessage("The method at 9:15 in " + root.resolve(SHOP)
                        + " cannot move to \"count\": it can move to tag");
    }

    @Test
    void rejectsMissingCollaboratorsAndArguments() throws IOException {
        project(MemberMoveScenarios.MOVE_A_STATIC_METHOD);
        Path file = root.resolve(SHOP);
        var position = new Position(5, 22);

        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new MoveStaticMember(null, new NioFileStore()));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new MoveStaticMember(server, null));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new MoveInstanceMethod(null, new NioFileStore()));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new MoveInstanceMethod(server, null));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> staticMove().apply(null, position, "a.B"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> staticMove().apply(file, null, "a.B"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> staticMove().dryRun(file, position, " "));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> instanceMove().apply(null, position, "b"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> instanceMove().apply(file, null, "b"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> instanceMove().dryRun(file, position, null));
    }
}

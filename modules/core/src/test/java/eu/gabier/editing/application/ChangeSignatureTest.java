package eu.gabier.editing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import eu.gabier.editing.domain.ChangeReport;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.LanguageServerException;
import eu.gabier.editing.domain.NewSignature;
import eu.gabier.editing.fixtures.FakeJavaLanguageServer;
import eu.gabier.editing.fixtures.Scenario;
import eu.gabier.editing.fixtures.Scenario.Request;
import eu.gabier.editing.fixtures.SignatureScenarios;
import eu.gabier.editing.infrastructure.secondary.NioFileStore;
import eu.gabier.shared.error.domain.MissingMandatoryValueException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChangeSignatureTest {

    private static final String PRICING = "src/main/java/demo/Pricing.java";
    private static final String FLAT = "src/main/java/demo/FlatPricing.java";
    private static final String CHECKOUT = "src/main/java/demo/app/Checkout.java";

    @TempDir
    Path root;

    private FakeJavaLanguageServer server;
    private ChangeSignature change;

    /** Writes the project of the scenario and plays it with a fake scripted by it; gives its request, in the root. */
    private Request.ChangeSignature project(Scenario scenario) throws IOException {
        server = new FakeJavaLanguageServer(root);
        scenario.writeProject(root);
        server.scripted(scenario);
        change = new ChangeSignature(server, new NioFileStore());

        return ((Request.ChangeSignature) scenario.request()).resolvedIn(root);
    }

    private String text(String relative) throws IOException {
        return Files.readString(root.resolve(relative));
    }

    private ChangeReport apply(Request.ChangeSignature request) {
        return change.apply(request.file(), request.position(), request.signature());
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

    @Test
    void addsAParameterToTheDeclarationItsImplementationsAndEveryCall() throws IOException {
        var request = project(SignatureScenarios.ADD_A_PARAMETER);

        ChangeReport report = apply(request);

        assertThat(text(PRICING)).contains("int price(int quantity, int unit, String currency, int discount);");
        assertThat(text(FLAT)).contains("public int price(int quantity, int unit, String currency, int discount) {");
        assertThat(text(CHECKOUT)).contains("pricing.price(2, 30, \"EUR\", 0) + pricing.price(1, 5, \"CHF\", 0);");
        assertThat(report.modified())
                .containsExactlyInAnyOrder(root.resolve(PRICING), root.resolve(FLAT), root.resolve(CHECKOUT));
        assertThat(report.created()).isEmpty();
        assertThat(report.deleted()).isEmpty();
        assertThat(report.renamed()).isEmpty();
    }

    @Test
    void reordersTheParametersAndTheArguments() throws IOException {
        apply(project(SignatureScenarios.REORDER_PARAMETERS));

        assertThat(text(PRICING)).contains("int price(int unit, int quantity, String currency);");
        assertThat(text(CHECKOUT)).contains("pricing.price(30, 2, \"EUR\") + pricing.price(5, 1, \"CHF\");");
    }

    @Test
    void removesTheParameterThatTheListDoesNotName() throws IOException {
        apply(project(SignatureScenarios.REMOVE_A_PARAMETER));

        assertThat(text(FLAT)).contains("public int price(int quantity, int unit) {");
        assertThat(text(CHECKOUT)).contains("pricing.price(2, 30) + pricing.price(1, 5);");
    }

    @Test
    void changesTheReturnTypeAndTheTypeOfAKeptParameterAndLeavesTheCallsAsTheyAre() throws IOException {
        var request = project(SignatureScenarios.CHANGE_THE_RETURN_TYPE_AND_THE_TYPE_OF_A_PARAMETER);
        var calls = text(CHECKOUT);

        apply(request);

        assertThat(text(PRICING)).contains("Integer price(int quantity, int unit, CharSequence currency);");
        assertThat(text(FLAT)).contains("public Integer price(int quantity, int unit, CharSequence currency) {");
        assertThat(text(CHECKOUT)).isEqualTo(calls);
        assertThat(server.asked()).containsExactly(request);
    }

    @Test
    void givesTheNewReturnTypeToTheOverrideThatHadANarrowerOne() throws IOException {
        apply(project(SignatureScenarios.CHANGE_THE_RETURN_TYPE_OF_AN_OVERRIDDEN_METHOD));

        assertThat(text("src/main/java/demo/Till.java"))
                .contains("    public Serializable open(int drawer) {")
                .contains("        public Serializable open(int drawer) {");
    }

    @Test
    void importsTheTypeOfAnAddedParameterInTheDeclarations() throws IOException {
        apply(project(SignatureScenarios.ADD_A_PARAMETER_OF_A_TYPE_TO_IMPORT));

        assertThat(text(PRICING))
                .startsWith("package demo;\n\nimport java.util.List;\n\n")
                .contains("List<String> labels");
        assertThat(text(CHECKOUT)).contains("pricing.price(2, 30, \"EUR\", java.util.List.of())");
    }

    @Test
    void changesTheSignatureOfAConstructorAndTheCallsAndMarksTheNewParameterInTheJavadoc() throws IOException {
        apply(project(SignatureScenarios.ADD_A_PARAMETER_TO_A_CONSTRUCTOR));

        assertThat(text("src/main/java/demo/Money.java"))
                .contains("     * @param cents how much\n     * @param currency TODO\n     */\n")
                .contains("public Money(int cents, String currency) {")
                .contains("return new Money(0, \"EUR\");");
    }

    @Test
    void doesNotBlameThePositionWhenTheServerFoundTheMethodAndChangesNothing() throws IOException {
        assertRefused(
                SignatureScenarios.CHANGE_SIGNATURE_IN_A_FILE_WITH_NO_TYPE_OF_ITS_NAME,
                LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE,
                "The signature of the method at 3:8 in {root}/src/main/java/demo/Odd.java cannot be changed: the"
                        + " language server found the method, but gives no change for it and no reason");
    }

    @Test
    void asksTheServerOnceForTheFileThePositionAndTheListAsGiven() throws IOException {
        var request = project(SignatureScenarios.ADD_A_PARAMETER);

        apply(request);

        assertThat(server.asked()).containsExactly(request);
    }

    @Test
    void writesNothingOnADryRunAndGivesTheSameReportAsTheRealRun() throws IOException {
        var request = project(SignatureScenarios.REORDER_PARAMETERS);
        Map<Path, String> before = snapshot();

        ChangeReport planned = change.dryRun(request.file(), request.position(), request.signature());

        assertThat(snapshot()).isEqualTo(before);
        assertThat(planned.diff()).contains("+    int price(int unit, int quantity, String currency);");
        assertThat(apply(request)).isEqualTo(planned);
    }

    private void assertRefused(Scenario scenario, LanguageServerErrorKey key, String message) throws IOException {
        var request = project(scenario);
        Map<Path, String> before = snapshot();

        assertThatExceptionOfType(LanguageServerException.class)
                .isThrownBy(() -> apply(request))
                .satisfies(refused -> assertThat(refused.key()).isEqualTo(key))
                .withMessage(message.replace("{root}", root.toString()));

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void refusesAPositionOutsideTheDeclarationOfAMethod() throws IOException {
        assertRefused(
                SignatureScenarios.CHANGE_SIGNATURE_AT_A_CALL,
                LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE,
                "The signature of the method at 6:23 in {root}/" + CHECKOUT + " cannot be changed: the position is not"
                        + " in the declaration of a method (its"
                        + " name, its parameters or its return"
                        + " type), or the language server gives no"
                        + " reason");
    }

    @Test
    void refusesToKeepAParameterTheMethodDoesNotHaveAndNamesThoseItHas() throws IOException {
        assertRefused(
                SignatureScenarios.KEEP_A_PARAMETER_THE_METHOD_DOES_NOT_HAVE,
                LanguageServerErrorKey.NO_SUCH_PARAMETER,
                "The method at 3:8 in {root}/" + PRICING
                        + " has no parameter named \"price\": it has quantity, unit, currency");
    }

    @Test
    void reportsAServerThatIsNotReady() throws IOException {
        assertRefused(
                SignatureScenarios.CHANGE_SIGNATURE_WHILE_THE_SERVER_IMPORTS,
                LanguageServerErrorKey.NOT_READY,
                "The language server is still importing the project: try again later");
    }

    @Test
    void rejectsMissingCollaboratorsAndArguments() throws IOException {
        var request = project(SignatureScenarios.ADD_A_PARAMETER);

        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new ChangeSignature(null, new NioFileStore()));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new ChangeSignature(server, null));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> change.apply(null, request.position(), new NewSignature(List.of())));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> change.dryRun(request.file(), null, new NewSignature(List.of())));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> change.apply(request.file(), request.position(), null));
    }
}

package eu.gabier.editing.fixtures;

import static eu.gabier.editing.fixtures.Scenarios.edits;
import static eu.gabier.editing.fixtures.Scenarios.replace;

import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.SignatureParameter.Added;
import eu.gabier.editing.domain.SignatureParameter.Kept;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The contract scenarios of the change of the signature of a method ({@code gabier change-signature}), kept apart from
 * {@link Scenarios} for their size: they are part of its catalogue ({@link Scenarios#all()}) and are replayed like the
 * others. The project is an interface {@code Pricing} with a method of three parameters, the last of which nothing
 * uses, an implementation, and a class of another package that calls it twice.
 *
 * <ul>
 *   <li>jdtls is asked for the signature first ({@code java/getChangeSignatureInfo}, which gives the parameters and
 *       their places), then for the edit ({@code java/getRefactorEdit} with the command {@code changeSignature} and the
 *       whole new list). No setting and no client capability is needed.
 *   <li>It answers no signature for a position that is not in a declaration, and a message for a method that implements
 *       or overrides another; for a list it cannot take (the same as before, a name twice, a value that is not an
 *       expression) it answers no edit and shows its message ({@code window/showMessage}). The words of a scenario that
 *       has a reason are the fake's: the replay checks that jdtls gives one, not what it says.
 *   <li>jdtls writes the change whatever it breaks: a removed parameter that the body still uses, a signature that
 *       another method of the class has, a type that nothing imports, a method reference. Those cases have no scenario,
 *       as a replay compiles the project once the answer is applied; {@code gabier diagnostics} shows them.
 * </ul>
 */
public final class SignatureScenarios {

    private static final Path PRICING = Path.of("src/main/java/demo/Pricing.java");
    private static final Path FLAT = Path.of("src/main/java/demo/FlatPricing.java");
    private static final Path CHECKOUT = Path.of("src/main/java/demo/app/Checkout.java");
    private static final Path ELSEWHERE = Path.of("../outside/Elsewhere.java");

    private static final Map<Path, String> PROJECT = Map.of(PRICING, """
        package demo;

        public interface Pricing {
            int price(int quantity, int unit, String currency);
        }
        """, FLAT, """
        package demo;

        public class FlatPricing implements Pricing {
            @Override
            public int price(int quantity, int unit, String currency) {
                return quantity * unit;
            }
        }
        """, CHECKOUT, """
        package demo.app;

        import demo.Pricing;

        public class Checkout {
            public int total(Pricing pricing) {
                return pricing.price(2, 30, "EUR") + pricing.price(1, 5, "CHF");
            }
        }
        """);

    /** A parameter added at the end of a method of an interface: the implementation gets it, and every call the value. */
    public static final Scenario ADD_A_PARAMETER = new Scenario(
            "add-a-parameter-to-an-interface-method",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(
                            new Kept("quantity"),
                            new Kept("unit"),
                            new Kept("currency"),
                            new Added("int", "discount", "0"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(PRICING, replace(3, 14, 3, 53, "int quantity, int unit, String currency, int discount")),
                    edits(FLAT, replace(4, 21, 4, 60, "int quantity, int unit, String currency, int discount")),
                    edits(
                            CHECKOUT,
                            replace(6, 29, 6, 41, "2, 30, \"EUR\", 0"),
                            replace(6, 59, 6, 70, "1, 5, \"CHF\", 0"))))));

    /** The parameters in another order: the arguments of every call follow them. */
    public static final Scenario REORDER_PARAMETERS = new Scenario(
            "reorder-the-parameters-of-a-method",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING, new Position(3, 8), List.of(new Kept("unit"), new Kept("quantity"), new Kept("currency"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(PRICING, replace(3, 14, 3, 53, "int unit, int quantity, String currency")),
                    edits(FLAT, replace(4, 21, 4, 60, "int unit, int quantity, String currency")),
                    edits(
                            CHECKOUT,
                            replace(6, 29, 6, 41, "30, 2, \"EUR\""),
                            replace(6, 59, 6, 70, "5, 1, \"CHF\""))))));

    /** A parameter that the list does not name is removed, from the declarations and from the calls. */
    public static final Scenario REMOVE_A_PARAMETER = new Scenario(
            "remove-a-parameter-of-a-method",
            PROJECT,
            new Request.ChangeSignature(PRICING, new Position(3, 8), List.of(new Kept("quantity"), new Kept("unit"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(PRICING, replace(3, 14, 3, 53, "int quantity, int unit")),
                    edits(FLAT, replace(4, 21, 4, 60, "int quantity, int unit")),
                    edits(CHECKOUT, replace(6, 29, 6, 41, "2, 30"), replace(6, 59, 6, 70, "1, 5"))))));

    /**
     * A type written with its package: the declarations import it and name it by its simple name, and the calls get the
     * value as it was written.
     */
    public static final Scenario ADD_A_PARAMETER_OF_A_TYPE_TO_IMPORT = new Scenario(
            "add-a-parameter-of-a-type-to-import",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(
                            new Kept("quantity"),
                            new Kept("unit"),
                            new Kept("currency"),
                            new Added("java.util.List<String>", "labels", "java.util.List.of()"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(
                            PRICING,
                            replace(2, 0, 2, 0, "import java.util.List;\n\n"),
                            replace(3, 14, 3, 53, "int quantity, int unit, String currency, List<String> labels")),
                    edits(
                            FLAT,
                            replace(2, 0, 2, 0, "import java.util.List;\n\n"),
                            replace(4, 21, 4, 60, "int quantity, int unit, String currency, List<String> labels")),
                    edits(
                            CHECKOUT,
                            replace(6, 29, 6, 41, "2, 30, \"EUR\", java.util.List.of()"),
                            replace(6, 59, 6, 70, "1, 5, \"CHF\", java.util.List.of()"))))));

    /** A call is not the declaration: jdtls has no signature to change there. */
    public static final Scenario CHANGE_SIGNATURE_AT_A_CALL = new Scenario(
            "change-the-signature-at-a-call",
            PROJECT,
            new Request.ChangeSignature(
                    CHECKOUT,
                    new Position(6, 23),
                    List.of(new Kept("unit"), new Kept("quantity"), new Kept("currency"))),
            new Answer.Refused(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE));

    /** A method that implements another: jdtls changes it where it is declared only, and says which. */
    public static final Scenario CHANGE_SIGNATURE_OF_AN_IMPLEMENTATION = new Scenario(
            "change-the-signature-of-an-implementation",
            PROJECT,
            new Request.ChangeSignature(
                    FLAT, new Position(4, 15), List.of(new Kept("unit"), new Kept("quantity"), new Kept("currency"))),
            new Answer.Refused(
                    LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE,
                    List.of("the method implements one of another type")));

    /** A name that is not one of the parameters: the refusal names those the method has. */
    public static final Scenario KEEP_A_PARAMETER_THE_METHOD_DOES_NOT_HAVE = new Scenario(
            "keep-a-parameter-the-method-does-not-have",
            PROJECT,
            new Request.ChangeSignature(PRICING, new Position(3, 8), List.of(new Kept("quantity"), new Kept("price"))),
            new Answer.Refused(
                    LanguageServerErrorKey.NO_SUCH_PARAMETER, List.of("price", "quantity", "unit", "currency")));

    /** The list of the parameters as they are: jdtls refuses, as nothing would change. */
    public static final Scenario CHANGE_SIGNATURE_TO_THE_SAME = new Scenario(
            "change-the-signature-to-the-same-one",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING, new Position(3, 8), List.of(new Kept("quantity"), new Kept("unit"), new Kept("currency"))),
            new Answer.Refused(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("nothing would change")));

    /** The project is still being imported: the server cannot say what a change does. */
    public static final Scenario CHANGE_SIGNATURE_WHILE_THE_SERVER_IMPORTS = new Scenario(
            "change-a-signature-while-the-server-imports",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING, new Position(3, 8), List.of(new Kept("unit"), new Kept("quantity"), new Kept("currency"))),
            new Answer.Refused(LanguageServerErrorKey.NOT_READY));

    /** A file that is not in the project the server was started on. */
    public static final Scenario CHANGE_SIGNATURE_OUTSIDE_THE_PROJECT = new Scenario(
            "change-a-signature-of-a-file-outside-the-project",
            PROJECT,
            new Request.ChangeSignature(ELSEWHERE, new Position(0, 0), List.of(new Kept("unit"))),
            new Answer.Refused(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));

    private SignatureScenarios() {}

    static List<Scenario> all() {
        return List.of(
                ADD_A_PARAMETER,
                REORDER_PARAMETERS,
                REMOVE_A_PARAMETER,
                ADD_A_PARAMETER_OF_A_TYPE_TO_IMPORT,
                CHANGE_SIGNATURE_AT_A_CALL,
                CHANGE_SIGNATURE_OF_AN_IMPLEMENTATION,
                KEEP_A_PARAMETER_THE_METHOD_DOES_NOT_HAVE,
                CHANGE_SIGNATURE_TO_THE_SAME,
                CHANGE_SIGNATURE_WHILE_THE_SERVER_IMPORTS,
                CHANGE_SIGNATURE_OUTSIDE_THE_PROJECT);
    }
}

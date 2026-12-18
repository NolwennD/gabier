package eu.gabier.editing.fixtures;

import static eu.gabier.editing.fixtures.Scenarios.edits;
import static eu.gabier.editing.fixtures.Scenarios.replace;

import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.NewSignature;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.SignatureParameter.Added;
import eu.gabier.editing.domain.SignatureParameter.Kept;
import eu.gabier.editing.domain.SignatureParameter.Retyped;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The contract scenarios of the change of the signature of a method ({@code gabier change-signature}), kept apart from
 * {@link Scenarios} for their size: they are part of its catalogue ({@link Scenarios#all()}) and are replayed like the
 * others. The project is an interface {@code Pricing} with a method of three parameters, the last of which nothing
 * uses, an implementation, a class of another package that calls it twice, a class with a constructor that has a
 * Javadoc, a class with a method of variable arity and a method that a subclass overrides with a narrower return type,
 * a file with no type of its name, an annotation for types and an interface whose method returns nothing and has a
 * Javadoc.
 *
 * <ul>
 *   <li>jdtls is asked for the signature first ({@code java/getChangeSignatureInfo}, which gives the parameters and
 *       their places), then for the edit ({@code java/getRefactorEdit} with the command {@code changeSignature} and the
 *       new return type and the whole new list, each kept parameter at its old place with its type, new or not). No
 *       setting and no client capability is needed.
 *   <li>It answers no signature for a position that is not in a declaration, and a message for a method that implements
 *       or overrides another; for a list it cannot take (the same as before, a name twice, a value that is not an
 *       expression) it answers no edit and shows its message ({@code window/showMessage}). The words of a scenario that
 *       has a reason are the fake's: the replay checks that jdtls gives one, not what it says.
 *   <li>jdtls writes the change whatever it breaks: a removed parameter that the body still uses, a signature that
 *       another method of the class has, a type that nothing imports, a method reference, an argument, a {@code return}
 *       or a use of the result that no longer fits a new type. Those cases have no scenario, as a replay compiles the
 *       project once the answer is applied; {@code gabier diagnostics} shows them.
 *   <li>The methods that override take the new return type, one that had a narrower one too. A constructor has no
 *       return type: jdtls changes none, and writes a {@code @return} tag to complete in its Javadoc.
 * </ul>
 */
public final class SignatureScenarios {

    private static final Path PRICING = Path.of("src/main/java/demo/Pricing.java");
    private static final Path FLAT = Path.of("src/main/java/demo/FlatPricing.java");
    private static final Path CHECKOUT = Path.of("src/main/java/demo/app/Checkout.java");
    private static final Path MONEY = Path.of("src/main/java/demo/Money.java");
    private static final Path ODD = Path.of("src/main/java/demo/Odd.java");
    private static final Path SIZE = Path.of("src/main/java/demo/Size.java");
    private static final Path TILL = Path.of("src/main/java/demo/Till.java");
    private static final Path BELL = Path.of("src/main/java/demo/Bell.java");
    private static final Path ELSEWHERE = Path.of("../outside/Elsewhere.java");

    private static final Map<Path, String> PROJECT =
            Map.of(PRICING, """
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
                """, MONEY, """
                package demo;

                public class Money {
                    private final int cents;

                    /**
                     * An amount.
                     *
                     * @param cents how much
                     */
                    public Money(int cents) {
                        this.cents = cents;
                    }

                    public static Money zero() {
                        return new Money(0);
                    }

                    public int cents() {
                        return cents;
                    }
                }
                """, ODD, """
                package demo;

                class Other {
                    int twice(int amount) {
                        return amount * 2;
                    }
                }
                """, SIZE, """
                package demo;

                import java.lang.annotation.ElementType;
                import java.lang.annotation.Target;

                @Target(ElementType.TYPE_USE)
                public @interface Size {
                    int max();
                }
                """, TILL, """
                package demo;

                public class Till {
                    public Number open(int drawer) {
                        return drawer;
                    }

                    public void stock(String... items) {}

                    static class Locked extends Till {
                        @Override
                        public Integer open(int drawer) {
                            return 0;
                        }
                    }
                }
                """, BELL, """
                package demo;

                public interface Bell {
                    /**
                     * Rings.
                     */
                    void ring(int times);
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

    /** A constructor is changed as a method is, and its Javadoc gets a line to complete for the added parameter. */
    public static final Scenario ADD_A_PARAMETER_TO_A_CONSTRUCTOR = new Scenario(
            "add-a-parameter-to-a-constructor",
            PROJECT,
            new Request.ChangeSignature(
                    MONEY,
                    new Position(10, 11),
                    List.of(new Kept("cents"), new Added("String", "currency", "\"EUR\""))),
            new Answer.SignatureChanged(new ChangeSet(List.of(edits(
                    MONEY,
                    replace(9, 0, 9, 0, "     * @param currency TODO\n"),
                    replace(10, 17, 10, 26, "int cents, String currency"),
                    replace(15, 25, 15, 26, "0, \"EUR\""))))));

    /** jdtls takes an annotation with an attribute on the dimensions of an array, after the type of its elements. */
    public static final Scenario ADD_AN_ARRAY_PARAMETER_WITH_AN_ANNOTATION = new Scenario(
            "add-an-array-parameter-with-an-annotation",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(
                            new Kept("quantity"),
                            new Kept("unit"),
                            new Kept("currency"),
                            new Added("String @Size(max=3) []", "labels", "new String[0]"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(
                            PRICING,
                            replace(
                                    3,
                                    14,
                                    3,
                                    53,
                                    "int quantity, int unit, String currency, String @Size(max = 3) [] labels")),
                    edits(
                            FLAT,
                            replace(
                                    4,
                                    21,
                                    4,
                                    60,
                                    "int quantity, int unit, String currency, String @Size(max = 3) [] labels")),
                    edits(
                            CHECKOUT,
                            replace(6, 29, 6, 41, "2, 30, \"EUR\", new String[0]"),
                            replace(6, 59, 6, 70, "1, 5, \"CHF\", new String[0]"))))));

    /** An annotation before the type of an added parameter: jdtls refuses the type. */
    public static final Scenario ADD_A_PARAMETER_WITH_AN_ANNOTATION_BEFORE_ITS_TYPE = new Scenario(
            "add-a-parameter-with-an-annotation-before-its-type",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(
                            new Kept("quantity"),
                            new Kept("unit"),
                            new Kept("currency"),
                            new Added("@Size(max=3) String", "label", "\"\""))),
            new Answer.Refused(
                    LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("the type is not a valid one")));

    /** An annotation inside a type argument: jdtls fails on the request. */
    public static final Scenario ADD_A_PARAMETER_WITH_AN_ANNOTATED_TYPE_ARGUMENT = new Scenario(
            "add-a-parameter-with-an-annotated-type-argument",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(
                            new Kept("quantity"),
                            new Kept("unit"),
                            new Kept("currency"),
                            new Added("java.util.List<@Size(max=3) String>", "labels", "java.util.List.of()"))),
            new Answer.Refused(LanguageServerErrorKey.REQUEST_FAILED, List.of("-32603", "Internal error.")));

    /** jdtls finds the method of a file that has no type of its name, and gives neither a change nor a reason. */
    public static final Scenario CHANGE_SIGNATURE_IN_A_FILE_WITH_NO_TYPE_OF_ITS_NAME = new Scenario(
            "change-a-signature-in-a-file-with-no-type-of-its-name",
            PROJECT,
            new Request.ChangeSignature(
                    ODD, new Position(3, 8), List.of(new Kept("amount"), new Added("int", "factor", "2"))),
            new Answer.Refused(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("")));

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

    /** The return type and the type of a kept parameter at once: the calls keep their arguments. */
    public static final Scenario CHANGE_THE_RETURN_TYPE_AND_THE_TYPE_OF_A_PARAMETER = new Scenario(
            "change-the-return-type-and-the-type-of-a-parameter",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    new NewSignature(
                            "Integer",
                            List.of(new Kept("quantity"), new Kept("unit"), new Retyped("CharSequence", "currency")))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(
                            PRICING,
                            replace(3, 4, 3, 7, "Integer"),
                            replace(3, 14, 3, 53, "int quantity, int unit, CharSequence currency")),
                    edits(
                            FLAT,
                            replace(4, 11, 4, 14, "Integer"),
                            replace(4, 21, 4, 60, "int quantity, int unit, CharSequence currency"))))));

    /** The type of a kept parameter, written with its package: the declarations import it. */
    public static final Scenario CHANGE_THE_TYPE_OF_A_PARAMETER_TO_ONE_TO_IMPORT = new Scenario(
            "change-the-type-of-a-parameter-to-one-to-import",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(new Kept("quantity"), new Kept("unit"), new Retyped("java.io.Serializable", "currency"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(
                            PRICING,
                            replace(2, 0, 2, 0, "import java.io.Serializable;\n\n"),
                            replace(3, 14, 3, 53, "int quantity, int unit, Serializable currency")),
                    edits(
                            FLAT,
                            replace(2, 0, 2, 0, "import java.io.Serializable;\n\n"),
                            replace(4, 21, 4, 60, "int quantity, int unit, Serializable currency"))))));

    /**
     * The return type alone, one to import: the override of a subclass takes it too, although it had a narrower one.
     */
    public static final Scenario CHANGE_THE_RETURN_TYPE_OF_AN_OVERRIDDEN_METHOD = new Scenario(
            "change-the-return-type-of-an-overridden-method",
            PROJECT,
            new Request.ChangeSignature(
                    TILL, new Position(3, 18), new NewSignature("java.io.Serializable", List.of(new Kept("drawer")))),
            new Answer.SignatureChanged(new ChangeSet(List.of(edits(
                    TILL,
                    replace(2, 0, 2, 0, "import java.io.Serializable;\n\n"),
                    replace(3, 11, 3, 17, "Serializable"),
                    replace(11, 15, 11, 22, "Serializable"))))));

    /** A new return type, a new type, an addition and another order at once. */
    public static final Scenario CHANGE_TYPES_AND_ADD_AND_REORDER_PARAMETERS = new Scenario(
            "change-types-and-add-and-reorder-parameters",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    new NewSignature(
                            "Integer",
                            List.of(
                                    new Added("int", "discount", "0"),
                                    new Retyped("CharSequence", "currency"),
                                    new Kept("unit"),
                                    new Kept("quantity")))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(
                            PRICING,
                            replace(3, 4, 3, 7, "Integer"),
                            replace(3, 14, 3, 53, "int discount, CharSequence currency, int unit, int quantity")),
                    edits(
                            FLAT,
                            replace(4, 11, 4, 14, "Integer"),
                            replace(4, 21, 4, 60, "int discount, CharSequence currency, int unit, int quantity")),
                    edits(
                            CHECKOUT,
                            replace(6, 29, 6, 41, "0, \"EUR\", 30, 2"),
                            replace(6, 59, 6, 70, "0, \"CHF\", 5, 1"))))));

    /** A new type for a parameter while another one is removed. */
    public static final Scenario CHANGE_A_TYPE_AND_REMOVE_A_PARAMETER = new Scenario(
            "change-a-type-and-remove-a-parameter",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING, new Position(3, 8), List.of(new Retyped("Integer", "quantity"), new Kept("unit"))),
            new Answer.SignatureChanged(new ChangeSet(List.of(
                    edits(PRICING, replace(3, 14, 3, 53, "Integer quantity, int unit")),
                    edits(FLAT, replace(4, 21, 4, 60, "Integer quantity, int unit")),
                    edits(CHECKOUT, replace(6, 29, 6, 41, "2, 30"), replace(6, 59, 6, 70, "1, 5"))))));

    /** A method that returned nothing and now returns a value: its Javadoc gets a return tag to complete. */
    public static final Scenario CHANGE_A_VOID_METHOD_TO_RETURN_A_VALUE = new Scenario(
            "change-a-void-method-to-return-a-value",
            PROJECT,
            new Request.ChangeSignature(BELL, new Position(6, 9), new NewSignature("int", List.of(new Kept("times")))),
            new Answer.SignatureChanged(new ChangeSet(
                    List.of(edits(BELL, replace(5, 0, 5, 0, "     * @return TODO\n"), replace(6, 4, 6, 8, "int"))))));

    /** A constructor has no return type: jdtls changes none, and writes a line for it in the Javadoc. */
    public static final Scenario CHANGE_THE_RETURN_TYPE_OF_A_CONSTRUCTOR = new Scenario(
            "change-the-return-type-of-a-constructor",
            PROJECT,
            new Request.ChangeSignature(
                    MONEY, new Position(10, 11), new NewSignature("int", List.of(new Kept("cents")))),
            new Answer.SignatureChanged(
                    new ChangeSet(List.of(edits(MONEY, replace(9, 0, 9, 0, "     * @return TODO\n"))))));

    /** The return type the method has: jdtls refuses, as nothing would change. */
    public static final Scenario CHANGE_THE_RETURN_TYPE_TO_THE_SAME = new Scenario(
            "change-the-return-type-to-the-same-one",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    new NewSignature("int", List.of(new Kept("quantity"), new Kept("unit"), new Kept("currency")))),
            new Answer.Refused(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("nothing would change")));

    /** A type that no parameter can have. */
    public static final Scenario CHANGE_THE_TYPE_OF_A_PARAMETER_TO_VOID = new Scenario(
            "change-the-type-of-a-parameter-to-void",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    List.of(new Kept("quantity"), new Kept("unit"), new Retyped("void", "currency"))),
            new Answer.Refused(
                    LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("the type is not a valid one")));

    /** An annotation before the return type: jdtls refuses the type. */
    public static final Scenario CHANGE_THE_RETURN_TYPE_TO_AN_ANNOTATED_ONE = new Scenario(
            "change-the-return-type-to-an-annotated-one",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    new NewSignature(
                            "@Deprecated int", List.of(new Kept("quantity"), new Kept("unit"), new Kept("currency")))),
            new Answer.Refused(
                    LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("the type is not a valid one")));

    /** An annotation inside a type argument of the return type: jdtls fails on the request. */
    public static final Scenario CHANGE_THE_RETURN_TYPE_TO_AN_ANNOTATED_TYPE_ARGUMENT = new Scenario(
            "change-the-return-type-to-an-annotated-type-argument",
            PROJECT,
            new Request.ChangeSignature(
                    PRICING,
                    new Position(3, 8),
                    new NewSignature(
                            "java.util.List<@Size(max=3) String>",
                            List.of(new Kept("quantity"), new Kept("unit"), new Kept("currency")))),
            new Answer.Refused(LanguageServerErrorKey.REQUEST_FAILED, List.of("-32603", "Internal error.")));

    /** The last parameter keeps its variable arity: jdtls does not make an array of it. */
    public static final Scenario CHANGE_A_VARARGS_PARAMETER_TO_AN_ARRAY = new Scenario(
            "change-a-varargs-parameter-to-an-array",
            PROJECT,
            new Request.ChangeSignature(TILL, new Position(7, 16), List.of(new Retyped("String[]", "items"))),
            new Answer.Refused(
                    LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE, List.of("the ellipsis cannot be removed")));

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
                ADD_A_PARAMETER_TO_A_CONSTRUCTOR,
                ADD_AN_ARRAY_PARAMETER_WITH_AN_ANNOTATION,
                ADD_A_PARAMETER_WITH_AN_ANNOTATION_BEFORE_ITS_TYPE,
                ADD_A_PARAMETER_WITH_AN_ANNOTATED_TYPE_ARGUMENT,
                CHANGE_SIGNATURE_IN_A_FILE_WITH_NO_TYPE_OF_ITS_NAME,
                CHANGE_SIGNATURE_AT_A_CALL,
                CHANGE_SIGNATURE_OF_AN_IMPLEMENTATION,
                KEEP_A_PARAMETER_THE_METHOD_DOES_NOT_HAVE,
                CHANGE_SIGNATURE_TO_THE_SAME,
                CHANGE_THE_RETURN_TYPE_AND_THE_TYPE_OF_A_PARAMETER,
                CHANGE_THE_TYPE_OF_A_PARAMETER_TO_ONE_TO_IMPORT,
                CHANGE_THE_RETURN_TYPE_OF_AN_OVERRIDDEN_METHOD,
                CHANGE_TYPES_AND_ADD_AND_REORDER_PARAMETERS,
                CHANGE_A_TYPE_AND_REMOVE_A_PARAMETER,
                CHANGE_A_VOID_METHOD_TO_RETURN_A_VALUE,
                CHANGE_THE_RETURN_TYPE_OF_A_CONSTRUCTOR,
                CHANGE_THE_RETURN_TYPE_TO_THE_SAME,
                CHANGE_THE_TYPE_OF_A_PARAMETER_TO_VOID,
                CHANGE_THE_RETURN_TYPE_TO_AN_ANNOTATED_ONE,
                CHANGE_THE_RETURN_TYPE_TO_AN_ANNOTATED_TYPE_ARGUMENT,
                CHANGE_A_VARARGS_PARAMETER_TO_AN_ARRAY,
                CHANGE_SIGNATURE_WHILE_THE_SERVER_IMPORTS,
                CHANGE_SIGNATURE_OUTSIDE_THE_PROJECT);
    }
}

package eu.gabier.editing.fixtures;

import static eu.gabier.editing.fixtures.Scenarios.edits;
import static eu.gabier.editing.fixtures.Scenarios.replace;

import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The contract scenarios of the move of a member to another class ({@code gabier move-static-member} and {@code gabier
 * move-instance-method}), kept apart from {@link Scenarios} for their size: they are part of its catalogue ({@link
 * Scenarios#all()}) and are replayed like the others. The project is a {@code Shop} with a constant, a static method, an
 * instance method that takes a {@code Tag}, a field {@code tag} of that type, a method that uses the field and a static
 * nested type, a {@code Tag}, an empty {@code Taxes} in another package, and a {@code Till} that uses them.
 *
 * <ul>
 *   <li>jdtls has a move for each kind, with no setting and no client capability: {@code java/move} with {@code
 *       moveStaticMember} and the qualified name of the type, and with {@code moveInstanceMethod} and one of the
 *       destinations that {@code java/getMoveDestinations} gives (the parameters of the method and the fields of its
 *       class whose type is a class of the project). It creates no type.
 *   <li>A refusal comes with the message of jdtls. The words of a scenario that has a reason are the fake's: the replay
 *       checks that jdtls gives one, not what it says.
 *   <li>jdtls writes the move whatever it breaks (a member of the same signature in the type). That case has no
 *       scenario, as a replay compiles the project once the answer is applied; {@code gabier diagnostics} shows it.
 * </ul>
 */
public final class MemberMoveScenarios {

    private static final Path SHOP = Path.of("src/main/java/demo/Shop.java");
    private static final Path TAG = Path.of("src/main/java/demo/Tag.java");
    private static final Path TAXES = Path.of("src/main/java/demo/money/Taxes.java");
    private static final Path TILL = Path.of("src/main/java/demo/app/Till.java");
    private static final Path ELSEWHERE = Path.of("../outside/Elsewhere.java");

    private static final Map<Path, String> PROJECT = Map.of(SHOP, """
        package demo;

        public class Shop {
            public static final int RATE = 20;

            public static int gross(int net) {
                return net + net * RATE / 100;
            }

            public int label(Tag tag, int count) {
                return tag.width() + count;
            }

            public final Tag tag = new Tag();

            public int size(int count) {
                return tag.width() * count;
            }

            public static class Line {
                public int total(int net) {
                    return net * 2;
                }
            }
        }
        """, TAG, """
        package demo;

        public class Tag {
            public int width() {
                return 3;
            }
        }
        """, TAXES, """
        package demo.money;

        public class Taxes {
        }
        """, TILL, """
        package demo.app;

        import static demo.Shop.gross;

        import demo.Shop;
        import demo.Tag;

        public class Till {
            public int pay(Shop shop) {
                return gross(10) + Shop.RATE + shop.label(new Tag(), 2);
            }

            public int pack(Shop shop) {
                return shop.size(1);
            }

            public int line() {
                return new Shop.Line().total(1);
            }
        }
        """);

    /** A static method that a class of another package calls through a static import, moved to a third package. */
    public static final Scenario MOVE_A_STATIC_METHOD = new Scenario(
            "move-a-static-method-to-another-class",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(5, 22), "demo.money.Taxes"),
            new Answer.MemberMoved(new ChangeSet(List.of(
                    edits(
                            TILL,
                            replace(2, 0, 4, 0, ""),
                            replace(5, 0, 6, 0, "import demo.Tag;\nimport demo.money.Taxes;\n"),
                            replace(9, 15, 9, 24, "Taxes.gross(10)")),
                    edits(SHOP, replace(5, 0, 9, 0, "")),
                    edits(
                            TAXES,
                            replace(0, 0, 2, 0, "package demo.money;\n\nimport demo.Shop;\n\n"),
                            replace(
                                    2,
                                    20,
                                    3,
                                    1,
                                    "\n\n"
                                            + "    public static int gross(int net) {\n"
                                            + "        return net + net * Shop.RATE / 100;\n"
                                            + "    }\n"
                                            + "}"))))));

    /** A constant: the method that stays and the class that reads it name it by its new class. */
    public static final Scenario MOVE_A_CONSTANT = new Scenario(
            "move-a-constant-to-another-class",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(3, 28), "demo.money.Taxes"),
            new Answer.MemberMoved(new ChangeSet(List.of(
                    edits(
                            TILL,
                            replace(5, 0, 6, 0, "import demo.Tag;\nimport demo.money.Taxes;\n"),
                            replace(9, 27, 9, 36, "Taxes.RATE")),
                    edits(
                            SHOP,
                            replace(0, 0, 2, 0, "package demo;\n\nimport demo.money.Taxes;\n\n"),
                            replace(3, 0, 5, 0, ""),
                            replace(6, 21, 6, 31, "net * Taxes.RATE")),
                    edits(TAXES, replace(2, 20, 3, 1, "\n\n    public static final int RATE = 20;\n}"))))));

    /** A method moved to the type of a parameter: the parameter becomes the instance, at the declaration and the call. */
    public static final Scenario MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER = new Scenario(
            "move-an-instance-method-to-the-type-of-a-parameter",
            PROJECT,
            new Request.MoveInstanceMethod(SHOP, new Position(9, 15), "tag"),
            new Answer.MemberMoved(new ChangeSet(List.of(
                    edits(SHOP, replace(8, 0, 12, 0, "")),
                    edits(
                            TAG,
                            replace(
                                    4,
                                    0,
                                    6,
                                    0,
                                    "        return 3;\n"
                                            + "    }\n\n"
                                            + "    public int label(int count) {\n"
                                            + "        return width() + count;\n"
                                            + "    }\n")),
                    edits(TILL, replace(9, 39, 9, 63, "new Tag().label(2)"))))));

    /** A method moved to the type of a field: the call goes through the field. */
    public static final Scenario MOVE_AN_INSTANCE_METHOD_TO_A_FIELD = new Scenario(
            "move-an-instance-method-to-the-type-of-a-field",
            PROJECT,
            new Request.MoveInstanceMethod(SHOP, new Position(15, 15), "tag"),
            new Answer.MemberMoved(new ChangeSet(List.of(
                    edits(SHOP, replace(15, 0, 19, 0, "")),
                    edits(
                            TAG,
                            replace(
                                    6,
                                    0,
                                    6,
                                    0,
                                    "\n"
                                            + "    public int size(int count) {\n"
                                            + "        return width() * count;\n"
                                            + "    }\n")),
                    edits(TILL, replace(13, 20, 13, 20, "tag."))))));

    /** A static nested type moves as a static member does, and what names it follows. */
    public static final Scenario MOVE_A_STATIC_NESTED_TYPE = new Scenario(
            "move-a-static-nested-type-to-another-class",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(19, 24), "demo.money.Taxes"),
            new Answer.MemberMoved(new ChangeSet(List.of(
                    edits(SHOP, replace(18, 0, 24, 0, "")),
                    edits(
                            TAXES,
                            replace(
                                    3,
                                    0,
                                    3,
                                    0,
                                    "\n"
                                            + "    public static class Line {\n"
                                            + "        public int total(int net) {\n"
                                            + "            return net * 2;\n"
                                            + "        }\n"
                                            + "    }\n")),
                    edits(
                            TILL,
                            replace(6, 0, 6, 0, "import demo.money.Taxes;\n"),
                            replace(17, 19, 17, 23, "Taxes"))))));

    /** The type that takes a member must exist: nothing is created. */
    public static final Scenario MOVE_TO_A_CLASS_THAT_DOES_NOT_EXIST = new Scenario(
            "move-a-static-method-to-a-class-that-does-not-exist",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(5, 22), "demo.money.Prices"),
            new Answer.Refused(LanguageServerErrorKey.MEMBER_NOT_MOVABLE, List.of("the type cannot be found")));

    /** An instance method is no static member. */
    public static final Scenario MOVE_AN_INSTANCE_METHOD_AS_A_STATIC_MEMBER = new Scenario(
            "move-an-instance-method-as-a-static-member",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(9, 15), "demo.money.Taxes"),
            new Answer.Refused(LanguageServerErrorKey.MEMBER_NOT_MOVABLE, List.of("no member is selected")));

    /** A static method does not move to the type of a variable. */
    public static final Scenario MOVE_A_STATIC_METHOD_AS_AN_INSTANCE_METHOD = new Scenario(
            "move-a-static-method-as-an-instance-method",
            PROJECT,
            new Request.MoveInstanceMethod(SHOP, new Position(5, 22), "net"),
            new Answer.Refused(LanguageServerErrorKey.MEMBER_NOT_MOVABLE, List.of("the method is static")));

    /**
     * A parameter of a type that is not of the project takes no method: the refusal names those that do, and once the
     * name that a parameter and a field share.
     */
    public static final Scenario MOVE_TO_A_VARIABLE_THAT_CANNOT_TAKE_THE_METHOD = new Scenario(
            "move-an-instance-method-to-a-variable-that-cannot-take-it",
            PROJECT,
            new Request.MoveInstanceMethod(SHOP, new Position(9, 15), "count"),
            new Answer.Refused(LanguageServerErrorKey.NO_SUCH_TARGET, List.of("count", "tag")));

    /** The project is still being imported: the server cannot say what a move does. */
    public static final Scenario MOVE_A_STATIC_MEMBER_WHILE_THE_SERVER_IMPORTS = new Scenario(
            "move-a-static-member-while-the-server-imports",
            PROJECT,
            new Request.MoveStaticMember(SHOP, new Position(5, 22), "demo.money.Taxes"),
            new Answer.Refused(LanguageServerErrorKey.NOT_READY));

    /** The same for an instance method. */
    public static final Scenario MOVE_AN_INSTANCE_METHOD_WHILE_THE_SERVER_IMPORTS = new Scenario(
            "move-an-instance-method-while-the-server-imports",
            PROJECT,
            new Request.MoveInstanceMethod(SHOP, new Position(9, 15), "tag"),
            new Answer.Refused(LanguageServerErrorKey.NOT_READY));

    /** A file that is not in the project the server was started on. */
    public static final Scenario MOVE_A_STATIC_MEMBER_OUTSIDE_THE_PROJECT = new Scenario(
            "move-a-static-member-of-a-file-outside-the-project",
            PROJECT,
            new Request.MoveStaticMember(ELSEWHERE, new Position(0, 0), "demo.money.Taxes"),
            new Answer.Refused(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));

    /** The same for an instance method. */
    public static final Scenario MOVE_AN_INSTANCE_METHOD_OUTSIDE_THE_PROJECT = new Scenario(
            "move-an-instance-method-of-a-file-outside-the-project",
            PROJECT,
            new Request.MoveInstanceMethod(ELSEWHERE, new Position(0, 0), "tag"),
            new Answer.Refused(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT));

    private MemberMoveScenarios() {}

    static List<Scenario> all() {
        return List.of(
                MOVE_A_STATIC_METHOD,
                MOVE_A_CONSTANT,
                MOVE_AN_INSTANCE_METHOD_TO_A_PARAMETER,
                MOVE_AN_INSTANCE_METHOD_TO_A_FIELD,
                MOVE_A_STATIC_NESTED_TYPE,
                MOVE_TO_A_CLASS_THAT_DOES_NOT_EXIST,
                MOVE_AN_INSTANCE_METHOD_AS_A_STATIC_MEMBER,
                MOVE_A_STATIC_METHOD_AS_AN_INSTANCE_METHOD,
                MOVE_TO_A_VARIABLE_THAT_CANNOT_TAKE_THE_METHOD,
                MOVE_A_STATIC_MEMBER_WHILE_THE_SERVER_IMPORTS,
                MOVE_AN_INSTANCE_METHOD_WHILE_THE_SERVER_IMPORTS,
                MOVE_A_STATIC_MEMBER_OUTSIDE_THE_PROJECT,
                MOVE_AN_INSTANCE_METHOD_OUTSIDE_THE_PROJECT);
    }
}

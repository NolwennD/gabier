package eu.gabier.editing.fixtures;

import static eu.gabier.editing.fixtures.Scenarios.edits;
import static eu.gabier.editing.fixtures.Scenarios.replace;

import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.TextEdit;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The contract scenarios of the rename of a component of a record, kept apart from {@link Scenarios}: they are part of
 * its catalogue ({@link Scenarios#all()}) and are replayed like the others.
 *
 * <p>Three projects, each a record of a {@code label} and a {@code rank} and a class that reads it: {@code Mark} has a
 * compact constructor that uses {@code label}, {@code Canon} an explicit canonical constructor, {@code Tagged} an
 * explicit accessor. Each is a project of its own, so that the old name is gone from every file once the rename is
 * applied ({@code ScenariosTest}). jdtls renames the component from its place in the header, from the parameter of the
 * canonical constructor, from a call of the accessor and from an explicit accessor, to the same effect: the header, the
 * uses by simple name in the constructor and in the accessor, {@code this.label}, the explicit accessor, which stays an
 * accessor of the component (it is not renamed as a getter), and the calls of the accessor.
 */
public final class RecordRenameScenarios {

    private static final Path MARK = Path.of("src/main/java/demo/Mark.java");
    private static final Path CANON = Path.of("src/main/java/demo/Canon.java");
    private static final Path TAGGED = Path.of("src/main/java/demo/Tagged.java");
    private static final Path READER = Path.of("src/main/java/demo/Reader.java");

    private static final Map<Path, String> WITH_A_COMPACT_CONSTRUCTOR = Map.of(
            MARK, """
            package demo;

            public record Mark(String label, int rank) {
                public Mark {
                    if (rank < 0) {
                        throw new IllegalArgumentException(label);
                    }
                }
            }
            """,
            READER, """
            package demo;

            public class Reader {
                String read(Mark mark) {
                    return mark.label();
                }
            }
            """);

    private static final Map<Path, String> WITH_AN_EXPLICIT_CANONICAL_CONSTRUCTOR = Map.of(
            CANON, """
            package demo;

            public record Canon(String label, int rank) {
                public Canon(String label, int rank) {
                    this.label = label;
                    this.rank = rank;
                }
            }
            """,
            READER, """
            package demo;

            public class Reader {
                String read(Canon canon) {
                    return canon.label();
                }
            }
            """);

    private static final Map<Path, String> WITH_AN_EXPLICIT_ACCESSOR = Map.of(
            TAGGED, """
            package demo;

            public record Tagged(String label, int rank) {
                public String label() {
                    return label.trim();
                }
            }
            """,
            READER, """
            package demo;

            public class Reader {
                String read(Tagged tagged) {
                    return tagged.label();
                }
            }
            """);

    /** {@code label} in the header of a record with a compact constructor, which uses it by its simple name. */
    public static final Scenario RENAME_A_COMPONENT_OF_A_RECORD_WITH_A_COMPACT_CONSTRUCTOR = new Scenario(
            "rename-a-component-of-a-record-with-a-compact-constructor",
            WITH_A_COMPACT_CONSTRUCTOR,
            new Request.Rename(MARK, new Position(2, 26), "caption"),
            new Answer.Renamed(
                    new ChangeSet(List.of(edits(MARK, label(2, 26), label(5, 47)), edits(READER, label(4, 20))))));

    /** {@code label()} in a call of the accessor that the record gives: the component is renamed. */
    public static final Scenario RENAME_A_COMPONENT_OF_A_RECORD_FROM_A_CALL_OF_ITS_ACCESSOR = new Scenario(
            "rename-a-component-of-a-record-from-a-call-of-its-accessor",
            WITH_A_COMPACT_CONSTRUCTOR,
            new Request.Rename(READER, new Position(4, 20), "caption"),
            new Answer.Renamed(
                    new ChangeSet(List.of(edits(MARK, label(2, 26), label(5, 47)), edits(READER, label(4, 20))))));

    /** {@code label} in the header of a record with an explicit canonical constructor. */
    public static final Scenario RENAME_A_COMPONENT_OF_A_RECORD_WITH_AN_EXPLICIT_CANONICAL_CONSTRUCTOR = new Scenario(
            "rename-a-component-of-a-record-with-an-explicit-canonical-constructor",
            WITH_AN_EXPLICIT_CANONICAL_CONSTRUCTOR,
            new Request.Rename(CANON, new Position(2, 27), "caption"),
            new Answer.Renamed(new ChangeSet(List.of(
                    edits(CANON, label(2, 27), label(3, 24), label(4, 13), label(4, 21)),
                    edits(READER, label(4, 21))))));

    /** {@code label}, the parameter of the explicit canonical constructor: the component is renamed. */
    public static final Scenario RENAME_THE_PARAMETER_OF_AN_EXPLICIT_CANONICAL_CONSTRUCTOR = new Scenario(
            "rename-the-parameter-of-an-explicit-canonical-constructor",
            WITH_AN_EXPLICIT_CANONICAL_CONSTRUCTOR,
            new Request.Rename(CANON, new Position(3, 24), "caption"),
            new Answer.Renamed(new ChangeSet(List.of(
                    edits(CANON, label(2, 27), label(3, 24), label(4, 13), label(4, 21)),
                    edits(READER, label(4, 21))))));

    /** {@code label} in the header of a record with an explicit accessor: the accessor is renamed too. */
    public static final Scenario RENAME_A_COMPONENT_OF_A_RECORD_WITH_AN_EXPLICIT_ACCESSOR = new Scenario(
            "rename-a-component-of-a-record-with-an-explicit-accessor",
            WITH_AN_EXPLICIT_ACCESSOR,
            new Request.Rename(TAGGED, new Position(2, 28), "caption"),
            new Answer.Renamed(new ChangeSet(
                    List.of(edits(TAGGED, label(2, 28), label(3, 18), label(4, 15)), edits(READER, label(4, 22))))));

    /** {@code label}, the name of the explicit accessor: the component is renamed. */
    public static final Scenario RENAME_A_COMPONENT_OF_A_RECORD_FROM_ITS_EXPLICIT_ACCESSOR = new Scenario(
            "rename-a-component-of-a-record-from-its-explicit-accessor",
            WITH_AN_EXPLICIT_ACCESSOR,
            new Request.Rename(TAGGED, new Position(3, 18), "caption"),
            new Answer.Renamed(new ChangeSet(
                    List.of(edits(TAGGED, label(2, 28), label(3, 18), label(4, 15)), edits(READER, label(4, 22))))));

    private RecordRenameScenarios() {}

    /** Every scenario of this class, in the order they are declared. */
    public static List<Scenario> all() {
        return List.of(
                RENAME_A_COMPONENT_OF_A_RECORD_WITH_A_COMPACT_CONSTRUCTOR,
                RENAME_A_COMPONENT_OF_A_RECORD_FROM_A_CALL_OF_ITS_ACCESSOR,
                RENAME_A_COMPONENT_OF_A_RECORD_WITH_AN_EXPLICIT_CANONICAL_CONSTRUCTOR,
                RENAME_THE_PARAMETER_OF_AN_EXPLICIT_CANONICAL_CONSTRUCTOR,
                RENAME_A_COMPONENT_OF_A_RECORD_WITH_AN_EXPLICIT_ACCESSOR,
                RENAME_A_COMPONENT_OF_A_RECORD_FROM_ITS_EXPLICIT_ACCESSOR);
    }

    /** The edit that writes {@code caption} over the {@code label} that starts at the position. */
    private static TextEdit label(int line, int column) {
        return replace(line, column, line, column + "label".length(), "caption");
    }
}

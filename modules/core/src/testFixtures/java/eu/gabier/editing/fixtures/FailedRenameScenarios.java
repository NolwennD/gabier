package eu.gabier.editing.fixtures;

import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The contract scenarios of the renames that jdtls fails on, kept apart from {@link Scenarios}: they are part of its
 * catalogue ({@link Scenarios#all()}) and are replayed like the others.
 *
 * <p>jdtls fails with the response error {@code -32603}, "Internal error", whose data is the stack trace of a {@code
 * NullPointerException}, when it renames the name of a module (checked on the real jdtls): its rename has no case for
 * it. The adapter relays the failure as a refusal with the key {@code REQUEST_FAILED}, whatever the request; the replay
 * compares the key, not the code or the words of jdtls.
 */
public final class FailedRenameScenarios {

    private static final Path MARK = Path.of("src/main/java/demo/Mark.java");

    /** What jdtls answers when a handler of its throws: the code of the response error and its message. */
    private static final List<String> INTERNAL_ERROR = List.of("-32603", "Internal error.");

    private static final Path MODULE_INFO = Path.of("src/main/java/module-info.java");

    /**
     * {@code demo.records} in {@code module demo.records {}}: jdtls fails on the name of a module (the same code and
     * message, with a {@code NullPointerException} whose element is null), since its rename has no case for it.
     */
    public static final Scenario RENAME_THE_NAME_OF_A_MODULE = new Scenario(
            "rename-the-name-of-a-module",
            Map.of(MODULE_INFO, """
                module demo.records {
                    exports demo;
                }
                """, MARK, """
                package demo;

                public record Mark(String label, int rank) {}
                """),
            new Request.Rename(MODULE_INFO, new Position(0, 7), "demo.renamed"),
            new Answer.Refused(LanguageServerErrorKey.REQUEST_FAILED, INTERNAL_ERROR));

    private FailedRenameScenarios() {}

    /** Every scenario of this class, in the order they are declared. */
    public static List<Scenario> all() {
        return List.of(RENAME_THE_NAME_OF_A_MODULE);
    }
}

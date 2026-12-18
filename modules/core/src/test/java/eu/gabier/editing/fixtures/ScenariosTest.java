package eu.gabier.editing.fixtures;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.editing.domain.ChangeApplier;
import eu.gabier.editing.domain.CleanUp;
import eu.gabier.editing.domain.DiagnosedFile;
import eu.gabier.editing.domain.Diagnostic;
import eu.gabier.editing.domain.FileChange;
import eu.gabier.editing.domain.FileChange.EditFile;
import eu.gabier.editing.domain.FileChange.RenameFile;
import eu.gabier.editing.domain.LanguageServerErrorKey;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.Range;
import eu.gabier.editing.domain.ReferenceLocations;
import eu.gabier.editing.domain.TextEdit;
import eu.gabier.editing.fixtures.Scenario.Answer;
import eu.gabier.editing.fixtures.Scenario.Request;
import eu.gabier.editing.infrastructure.secondary.NioFileStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The catalogue is data that adapters replay against a real server: it has to be coherent before it is trusted. */
class ScenariosTest {

    private static final List<Scenario> ALL = Scenarios.all();

    private static String lineOf(Scenario scenario, Path file, int line) {
        return scenario.files().get(file).split("\n", -1)[line];
    }

    /** The identifier that starts at the position, or an empty string if there is none. */
    private static String identifierAt(Scenario scenario, Path file, Position position) {
        String line = lineOf(scenario, file, position.line());
        int end = position.column();
        while (end < line.length() && Character.isJavaIdentifierPart(line.charAt(end))) {
            end++;
        }
        boolean startsHere =
                position.column() == 0 || !Character.isJavaIdentifierPart(line.charAt(position.column() - 1));

        return startsHere ? line.substring(position.column(), end) : "";
    }

    /** Both ends of the edit are in the text of the file, the end not before the start. */
    private static boolean isInsideItsFile(Scenario scenario, EditFile change, TextEdit edit) {
        return isInside(scenario, change.file(), edit.range().start())
                && isInside(scenario, change.file(), edit.range().end())
                && edit.range().start().compareTo(edit.range().end()) <= 0;
    }

    private static boolean isInside(Scenario scenario, Path file, Position position) {
        String[] lines = scenario.files().get(file).split("\n", -1);

        return position.line() < lines.length && position.column() <= lines[position.line()].length();
    }

    /** The name where it is a whole word: {@code greet} is in {@code greet(} and not in {@code greeter}. */
    private static Pattern wholeWord(String name) {
        return Pattern.compile("(?<![\\p{L}\\p{N}_$])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}_$])");
    }

    /**
     * What each file of the project should hold once the rename is applied: its source with the whole word of the old
     * name replaced by the new name, at the path where the change set moves it (the same path if it does not).
     */
    private static Map<Path, String> expectedAfter(Scenario inside, String oldName, String newName) {
        List<FileChange> changes = ((Answer.Renamed) inside.answer()).changes().changes();
        Map<Path, String> expected = new HashMap<>();

        inside.files().forEach((path, source) -> {
            Path movedTo = changes.stream()
                    .filter(RenameFile.class::isInstance)
                    .map(RenameFile.class::cast)
                    .filter(rename -> rename.from().equals(path))
                    .map(RenameFile::to)
                    .findFirst()
                    .orElse(path);
            expected.put(movedTo, wholeWord(oldName).matcher(source).replaceAll(Matcher.quoteReplacement(newName)));
        });

        return expected;
    }

    private static Map<Path, String> filesUnder(Path root) throws IOException {
        Map<Path, String> files = new HashMap<>();
        try (Stream<Path> written = Files.walk(root)) {
            for (Path file : written.filter(Files::isRegularFile).toList()) {
                files.put(file, Files.readString(file));
            }
        }

        return files;
    }

    /**
     * The source folder of a file of a scenario, relative to the root: {@code src/main/java} or {@code src/test/java},
     * under the folder of its project when the scenario has several.
     */
    private static Path sourceFolderOf(Path file) {
        int sources = file.getName(0).toString().equals("src") ? 0 : 1;

        return file.subpath(0, sources + 3);
    }

    private static List<Scenario> answeredWith(Class<? extends Answer> answer) {
        return ALL.stream()
                .filter(scenario -> answer.isInstance(scenario.answer()))
                .toList();
    }

    private static boolean renamesAPackage(Scenario scenario) {
        return PackageRenameScenarios.all().contains(scenario);
    }

    /** The renames of a symbol that is not a package: the next tests are about what such a rename has in common. */
    private static List<Scenario> symbolRenames() {
        return answeredWith(Answer.Renamed.class).stream()
                .filter(scenario -> !renamesAPackage(scenario))
                .toList();
    }

    @Test
    void holdsTheCleanFileTheErrorTheWarningTheFourRenamesAndTheRefusals() {
        assertThat(ALL.stream().map(Scenario::name))
                .containsExactly(
                        "diagnostics-of-a-clean-file",
                        "diagnostics-of-a-file-with-an-error",
                        "diagnostics-of-a-file-with-a-warning",
                        "diagnostics-while-the-server-imports",
                        "diagnostics-of-a-file-outside-the-project",
                        "diagnostics-of-a-file-that-does-not-exist",
                        "diagnostics-of-a-folder",
                        "rename-a-local-variable",
                        "rename-a-field",
                        "rename-a-method",
                        "rename-a-type",
                        "rename-where-there-is-no-symbol",
                        "rename-to-an-invalid-name",
                        "rename-while-the-server-imports",
                        "rename-a-file-outside-the-project",
                        "organize-imports-of-a-file",
                        "organize-imports-of-a-file-in-order",
                        "organize-imports-keeps-explicit-imports",
                        "organize-imports-of-a-project-without-settings",
                        "organize-imports-following-the-eclipse-preferences",
                        "organize-imports-keeps-explicit-imports-as-the-eclipse-preferences-say",
                        "organize-imports-following-the-eclipse-preferences-over-the-settings-of-vscode",
                        "organize-imports-leaves-the-defaults-of-jdtls-for-what-a-file-does-not-set",
                        "organize-imports-of-a-type-two-packages-declare",
                        "organize-imports-of-a-type-a-jdk-internal-class-also-declares",
                        "organize-imports-removes-an-unused-import-of-a-class-that-does-not-exist",
                        "organize-imports-refuses-a-used-import-jdtls-cannot-resolve",
                        "organize-imports-while-the-server-imports",
                        "organize-imports-of-a-file-outside-the-project",
                        "extract-a-variable",
                        "extract-a-variable-from-something-that-is-not-an-expression",
                        "extract-a-variable-from-a-statement",
                        "extract-a-variable-from-a-void-call",
                        "extract-a-variable-to-the-name-jdtls-proposes",
                        "extract-a-variable-to-a-name-in-use",
                        "extract-a-variable-to-an-invalid-name",
                        "extract-a-variable-while-the-server-imports",
                        "extract-a-variable-of-a-file-outside-the-project",
                        "extract-a-method-that-uses-a-local-variable",
                        "extract-a-method-that-assigns-a-local-variable",
                        "extract-a-method-from-an-expression",
                        "extract-a-method-from-something-that-is-not-an-expression",
                        "extract-a-method-from-half-a-statement",
                        "extract-a-method-from-a-branch-that-returns",
                        "extract-a-method-to-an-invalid-name",
                        "extract-a-method-to-a-name-in-use",
                        "extract-a-method-to-the-name-of-an-overload",
                        "extract-a-method-while-the-server-imports",
                        "extract-a-method-of-a-file-outside-the-project",
                        "extract-a-constant",
                        "extract-a-constant-from-something-that-is-not-an-expression",
                        "extract-a-constant-that-uses-a-local-variable",
                        "extract-a-constant-to-an-invalid-name",
                        "extract-a-constant-while-the-server-imports",
                        "extract-a-constant-of-a-file-outside-the-project",
                        "extract-a-field",
                        "extract-a-field-from-something-that-is-not-an-expression",
                        "extract-a-field-from-outside-a-class-body",
                        "extract-a-field-to-an-invalid-name",
                        "extract-a-field-while-the-server-imports",
                        "extract-a-field-of-a-file-outside-the-project",
                        "move-a-static-nested-type",
                        "move-an-inner-type-that-does-not-use-the-outer-instance",
                        "move-an-inner-type-that-uses-the-outer-instance",
                        "move-the-type-that-encloses-a-position-in-its-method",
                        "move-a-type-from-a-position-outside-any-type",
                        "move-a-top-level-type",
                        "move-a-type-to-a-file-that-exists",
                        "move-a-type-while-the-server-imports",
                        "move-a-type-of-a-file-outside-the-project",
                        "inline-a-local-variable",
                        "inline-a-local-variable-from-one-of-its-uses",
                        "inline-a-method",
                        "inline-one-call-of-a-method",
                        "inline-a-constant",
                        "inline-one-use-of-a-constant",
                        "inline-where-there-is-nothing-to-inline",
                        "inline-a-variable-assigned-twice",
                        "inline-a-recursive-method",
                        "inline-an-abstract-method",
                        "inline-while-the-server-imports",
                        "inline-a-file-outside-the-project",
                        "create-a-class",
                        "create-an-interface",
                        "create-a-record",
                        "create-an-enum",
                        "create-a-type-in-the-default-package",
                        "create-a-type-in-a-subpackage",
                        "create-a-type-in-a-new-package",
                        "create-a-type-while-the-server-imports",
                        "create-a-type-outside-the-project",
                        "create-a-type-outside-the-source-folders",
                        "create-a-package-info",
                        "create-a-package-info-in-a-subpackage",
                        "create-a-package-info-in-a-new-package",
                        "create-a-package-info-in-the-default-package",
                        "create-a-package-info-outside-the-source-folders",
                        "create-a-package-info-while-the-server-imports",
                        "create-a-package-info-outside-the-project",
                        "references-of-a-type",
                        "references-of-a-method-with-its-declaration",
                        "references-of-a-field-without-its-accessors",
                        "references-of-a-local-variable",
                        "references-of-a-symbol-nothing-uses",
                        "references-where-there-is-no-symbol",
                        "references-from-a-comment",
                        "references-of-a-type-that-does-not-resolve",
                        "references-while-the-server-imports",
                        "references-of-a-file-outside-the-project",
                        "move-a-class-to-an-existing-package",
                        "move-several-classes-to-an-existing-package",
                        "move-a-class-to-a-new-package",
                        "move-a-test-class-to-a-new-package",
                        "move-the-last-class-of-a-package",
                        "move-the-last-class-of-a-package-that-has-a-package-info",
                        "move-a-class-that-another-module-uses",
                        "move-a-class-with-nested-types-that-another-module-uses",
                        "move-every-class-of-an-exported-package-to-an-exported-package",
                        "move-the-last-class-of-an-exported-and-opened-package",
                        "move-a-class-to-the-package-it-is-in",
                        "move-a-class-to-a-package-that-has-a-file-of-its-name",
                        "move-a-file-that-is-not-a-java-source",
                        "move-a-file-of-no-source-folder",
                        "move-files-of-two-source-folders",
                        "move-a-file-that-does-not-exist",
                        "move-a-folder",
                        "move-a-file-outside-the-project",
                        "move-while-the-server-imports",
                        "add-a-parameter-to-an-interface-method",
                        "reorder-the-parameters-of-a-method",
                        "remove-a-parameter-of-a-method",
                        "add-a-parameter-of-a-type-to-import",
                        "add-a-parameter-to-a-constructor",
                        "add-an-array-parameter-with-an-annotation",
                        "add-a-parameter-with-an-annotation-before-its-type",
                        "add-a-parameter-with-an-annotated-type-argument",
                        "change-a-signature-in-a-file-with-no-type-of-its-name",
                        "change-the-signature-at-a-call",
                        "change-the-signature-of-an-implementation",
                        "keep-a-parameter-the-method-does-not-have",
                        "change-the-signature-to-the-same-one",
                        "change-the-return-type-and-the-type-of-a-parameter",
                        "change-the-type-of-a-parameter-to-one-to-import",
                        "change-the-return-type-of-an-overridden-method",
                        "change-types-and-add-and-reorder-parameters",
                        "change-a-type-and-remove-a-parameter",
                        "change-a-void-method-to-return-a-value",
                        "change-the-return-type-of-a-constructor",
                        "change-the-return-type-to-the-same-one",
                        "change-the-type-of-a-parameter-to-void",
                        "change-the-return-type-to-an-annotated-one",
                        "change-the-return-type-to-an-annotated-type-argument",
                        "change-a-varargs-parameter-to-an-array",
                        "change-a-signature-while-the-server-imports",
                        "change-a-signature-of-a-file-outside-the-project",
                        "move-a-static-method-to-another-class",
                        "move-a-constant-to-another-class",
                        "move-an-instance-method-to-the-type-of-a-parameter",
                        "move-an-instance-method-to-the-type-of-a-field",
                        "move-a-static-nested-type-to-another-class",
                        "move-a-static-method-to-a-class-that-does-not-exist",
                        "move-an-instance-method-as-a-static-member",
                        "move-a-static-method-as-an-instance-method",
                        "move-an-instance-method-to-a-variable-that-cannot-take-it",
                        "move-a-static-member-while-the-server-imports",
                        "move-an-instance-method-while-the-server-imports",
                        "move-a-static-member-of-a-file-outside-the-project",
                        "move-an-instance-method-of-a-file-outside-the-project",
                        "rename-a-package",
                        "rename-a-package-up-to-the-source-folder",
                        "rename-a-package-to-an-invalid-name",
                        "rename-a-package-to-a-package-that-exists",
                        "rename-a-package-that-holds-no-class",
                        "diagnostics-after-renaming-a-package-in-both-source-sets",
                        "organize-imports-after-renaming-a-package-in-both-source-sets",
                        "clean-up-a-concatenation-into-a-text-block",
                        "clean-up-with-two-clean-ups",
                        "clean-up-a-file-that-is-clean",
                        "clean-up-while-the-server-imports",
                        "clean-up-a-file-outside-the-project",
                        "code-actions-on-a-type-that-is-not-imported",
                        "code-actions-on-a-concatenation",
                        "code-actions-on-the-name-of-a-method",
                        "code-actions-on-the-use-of-a-constant",
                        "code-actions-on-a-method-that-can-be-made-static",
                        "code-actions-where-nothing-is-offered",
                        "code-actions-while-the-server-imports",
                        "code-actions-of-a-file-outside-the-project",
                        "apply-the-import-of-a-type",
                        "apply-a-rewrite-of-a-concatenation",
                        "apply-an-action-that-is-a-command",
                        "rename-a-component-of-a-record-with-a-compact-constructor",
                        "rename-a-component-of-a-record-from-a-call-of-its-accessor",
                        "rename-a-component-of-a-record-with-an-explicit-canonical-constructor",
                        "rename-the-parameter-of-an-explicit-canonical-constructor",
                        "rename-a-component-of-a-record-with-an-explicit-accessor",
                        "rename-a-component-of-a-record-from-its-explicit-accessor",
                        "rename-the-name-of-a-module",
                        "diagnostics-of-the-whole-project",
                        "diagnostics-of-the-whole-project-while-the-server-imports");
    }

    @Test
    void refusesForEachReasonOfThePortOnTheCodeActionsOfARange() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.CodeActions)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.NOT_READY, LanguageServerErrorKey.FILE_OUTSIDE_PROJECT);
    }

    @Test
    void asksForTheActionsOfTheTypeThatIsNotImportedWhereItIsWritten() {
        var request = (Request.CodeActions) CodeActionScenarios.CODE_ACTIONS_ON_A_TYPE_THAT_IS_NOT_IMPORTED.request();
        String source = CodeActionScenarios.CODE_ACTIONS_ON_A_TYPE_THAT_IS_NOT_IMPORTED
                .files()
                .get(request.file());

        assertThat(selected(source, request.range())).isEqualTo("List");
        assertThat(source).doesNotContain("import java.util.List");
    }

    @Test
    void asksForTheActionsOfTheConcatenationFromItsFirstLiteralToItsLast() {
        var request = (Request.CodeActions) CodeActionScenarios.CODE_ACTIONS_ON_A_CONCATENATION.request();
        String source =
                CodeActionScenarios.CODE_ACTIONS_ON_A_CONCATENATION.files().get(request.file());
        List<String> lines = source.lines().toList();

        assertThat(lines.get(request.range().start().line())
                        .substring(request.range().start().column()))
                .startsWith("\"Hello, ");
        assertThat(lines.get(request.range().end().line())
                        .substring(0, request.range().end().column()))
                .endsWith("\"Bye.\\n\"");
    }

    @Test
    void asksForTheActionsOfTheBlankLineAndOfTheNameOfTheMethodWhereTheyAre() {
        var blank = (Request.CodeActions) CodeActionScenarios.CODE_ACTIONS_WHERE_NOTHING_IS_OFFERED.request();
        var name = (Request.ApplyCodeAction) CodeActionScenarios.APPLY_AN_ACTION_THAT_IS_A_COMMAND.request();
        String source = CodeActionScenarios.CODE_ACTIONS_WHERE_NOTHING_IS_OFFERED
                .files()
                .get(blank.file());

        assertThat(source.lines().toList().get(blank.range().start().line())).isEmpty();
        assertThat(selected(source, name.range())).isEqualTo("names");
        assertThat(name.action().title()).contains("'" + selected(source, name.range()) + "'");
    }

    @Test
    void importsTheTypeAndWritesTheTextBlockOnceTheChangeSetsAreApplied(@TempDir Path directory) throws IOException {
        for (Scenario scenario : answeredWith(Answer.CodeActionApplied.class)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);

            new ChangeApplier(new NioFileStore()).apply(((Answer.CodeActionApplied) inside.answer()).changes());

            assertThat(Files.readString(inside.request().file()))
                    .as(scenario.name())
                    .satisfiesAnyOf(
                            text -> assertThat(text)
                                    .contains("import java.util.List;")
                                    .contains("public class Offers"),
                            text -> assertThat(text)
                                    .contains("return \"\"\"\n            Hello, \"world\"!\n")
                                    .endsWith("    }\n}\n"));
        }
    }

    @Test
    void refusesAnActionThatIsACommandAndAppliesTheOthers() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.ApplyCodeAction)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactly(LanguageServerErrorKey.NOT_APPLICABLE);
        assertThat(answeredWith(Answer.CodeActionApplied.class)).hasSize(2);
    }

    @Test
    void offersNothingOnABlankLineAndTheActionsAScenarioMustSeeElsewhere() {
        assertThat(answeredWith(Answer.Offered.class).stream()
                        .map(scenario -> ((Answer.Offered) scenario.answer())
                                .offered()
                                .actions()
                                .size()))
                .containsExactly(1, 2, 1, 5, 2, 0);
    }

    @Test
    void refusesForEachReasonOfThePortOnACleanUp() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.CleanUpFile)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.NOT_READY, LanguageServerErrorKey.FILE_OUTSIDE_PROJECT);
    }

    @Test
    void replacesTheWholeTextOfTheFileByTheCleanedUpOneWithNoConcatenationLeft(@TempDir Path directory)
            throws IOException {
        for (Scenario scenario : answeredWith(Answer.CleanedUp.class)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            String before = Files.readString(inside.request().file());

            new ChangeApplier(new NioFileStore()).apply(((Answer.CleanedUp) inside.answer()).changes());

            String after = Files.readString(inside.request().file());
            assertThat(after)
                    .as(scenario.name())
                    .isNotEqualTo(before)
                    .contains("\"\"\"")
                    .doesNotContain("+ \"");
            assertThat(before).as(scenario.name()).contains("+ \"");
        }
    }

    @Test
    void asksTheCleanUpsInTheOrderTheyAreAppliedAndKeepsTheCleanFileFreeOfConcatenations() {
        assertThat(((Request.CleanUpFile) CleanUpScenarios.CLEAN_UP_WITH_TWO_CLEAN_UPS.request()).cleanUps())
                .containsExactly(CleanUp.ADD_FINAL_MODIFIER, CleanUp.STRING_CONCAT_TO_TEXT_BLOCK);
        Scenario clean = CleanUpScenarios.CLEAN_UP_A_FILE_THAT_IS_CLEAN;

        assertThat(clean.files().get(clean.request().file())).doesNotContain("+ \"");
    }

    @Test
    void refusesForEachReasonOfThePortOnAnOrganizeImports() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.OrganizeImports)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.NOT_READY,
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.AMBIGUOUS_IMPORTS,
                        LanguageServerErrorKey.UNRESOLVED_IMPORTS);
    }

    @Test
    void refusesForEachReasonOfThePortOnARename() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.Rename)
                        .filter(scenario -> !renamesAPackage(scenario))
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.NO_SUCH_SYMBOL,
                        LanguageServerErrorKey.NOT_READY,
                        LanguageServerErrorKey.REQUEST_FAILED);
    }

    @Test
    void startsEveryRenameOfAPackageOnTheNameInAPackageLine() {
        for (Scenario scenario : PackageRenameScenarios.all()) {
            if (!(scenario.request() instanceof Request.Rename request)) {
                continue;
            }
            String line = lineOf(scenario, request.file(), request.position().line());
            int start = line.indexOf("package ") + "package ".length();
            int end = line.indexOf(';');

            assertThat(line).as(scenario.name()).startsWith("package ");
            assertThat(request.position().column()).as(scenario.name()).isBetween(start, end - 1);
        }
    }

    @Test
    void namesTheEmptyPackageUpToTheSegmentOfThePositionAndThePackageOfTheFile() {
        var scenario = PackageRenameScenarios.RENAME_A_PACKAGE_THAT_HOLDS_NO_CLASS;
        var request = (Request.Rename) scenario.request();
        String name = lineOf(scenario, request.file(), request.position().line())
                .substring("package ".length())
                .replace(";", "");
        int segmentEnd = name.indexOf('.', request.position().column() - "package ".length());
        var details = ((Answer.Refused) scenario.answer()).details();

        assertThat(details).containsExactly(name.substring(0, segmentEnd), name);
        assertThat(request.newName()).doesNotStartWith(details.getFirst());
        assertThat(scenario.files().entrySet())
                .filteredOn(file -> file.getKey().startsWith("src/main"))
                .noneMatch(file -> file.getValue().startsWith("package " + details.getFirst() + ";"));
    }

    @Test
    void movesEveryFileOfARenamedPackageToTheFolderOfItsNewPackageLine(@TempDir Path directory) throws IOException {
        for (Scenario scenario : answeredWith(Answer.Renamed.class)) {
            if (!renamesAPackage(scenario)) {
                continue;
            }
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);

            new ChangeApplier(new NioFileStore()).apply(((Answer.Renamed) inside.answer()).changes());

            Request.Rename request = (Request.Rename) scenario.request();
            String newName = request.newName();
            Path folder = root.resolve(sourceFolderOf(request.file())).resolve(newName.replace('.', '/'));
            try (Stream<Path> written = Files.list(folder)) {
                List<Path> moved = written.filter(Files::isRegularFile).toList();
                assertThat(moved).as(scenario.name()).isNotEmpty();
                for (Path file : moved) {
                    assertThat(Files.readString(file))
                            .as(scenario.name() + " in " + file)
                            .startsWith("package " + newName + ";");
                }
            }
        }
    }

    @Test
    void refusesForEachReasonOfThePortOnAnExtractVariable() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.ExtractVariable)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAnExtractMethod() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.ExtractMethod)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAnExtractConstant() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.ExtractConstant)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAnExtractField() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.ExtractField)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.INVALID_NAME,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_EXTRACTABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAMoveOfAType() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.MoveTypeToFile)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NOT_MOVABLE,
                        LanguageServerErrorKey.NOT_MOVABLE,
                        LanguageServerErrorKey.NOT_MOVABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAMoveToAPackage() {
        List<Answer.Refused> refusals = answeredWith(Answer.Refused.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.MoveToPackage)
                .map(scenario -> (Answer.Refused) scenario.answer())
                .toList();

        assertThat(refusals.stream().map(Answer.Refused::key))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_MISSING,
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NOT_A_FILE,
                        LanguageServerErrorKey.NOT_READY,
                        LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE,
                        LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE,
                        LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE,
                        LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE,
                        LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE);
        assertThat(refusals.stream()
                        .filter(refused -> refused.key() == LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE)
                        .map(Answer.Refused::details))
                .containsExactlyInAnyOrder(
                        List.of("already-in-package"),
                        List.of("name-taken"),
                        List.of("not-a-java-source"),
                        List.of("outside-source-folders"),
                        List.of("several-source-folders"));
    }

    @Test
    void movesEachFileToTheFolderOfThePackageUnderItsSourceFolderAndRewritesItsPackageLine(@TempDir Path directory)
            throws IOException {
        List<Scenario> moves = answeredWith(Answer.MovedToPackage.class);
        assertThat(moves).hasSize(10);
        for (Scenario scenario : moves) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.MoveToPackage) inside.request();

            new ChangeApplier(new NioFileStore()).apply(((Answer.MovedToPackage) inside.answer()).changes());

            for (Path file : request.files()) {
                Path sourceFolder = root.resolve(sourceFolderOf(root.relativize(file)));
                Path moved = sourceFolder.resolve(request.target().folder()).resolve(file.getFileName());
                assertThat(file).as(scenario.name()).doesNotExist();
                assertThat(Files.readString(moved))
                        .as(scenario.name())
                        .startsWith("package " + request.target().value() + ";\n");
            }
        }
    }

    @Test
    void listsTheChangesOfAMoveToAPackageAsTheEditsOfTheFilesByPathThenTheMovesByTheirOldPath() {
        for (Scenario scenario : answeredWith(Answer.MovedToPackage.class)) {
            List<FileChange> changes =
                    ((Answer.MovedToPackage) scenario.answer()).changes().changes();

            List<Path> edited = changes.stream()
                    .filter(FileChange.EditFile.class::isInstance)
                    .map(change -> ((FileChange.EditFile) change).file())
                    .toList();
            List<Path> moved = changes.stream()
                    .filter(FileChange.RenameFile.class::isInstance)
                    .map(change -> ((FileChange.RenameFile) change).from())
                    .toList();
            assertThat(changes.stream().limit(edited.size()))
                    .as(scenario.name() + ": the edits come first")
                    .allMatch(FileChange.EditFile.class::isInstance);
            assertThat(edited).as(scenario.name() + ": the edits by path").isSorted();
            assertThat(moved).as(scenario.name() + ": the moves by path").isSorted();
            assertThat(edited.size() + moved.size()).isEqualTo(changes.size());
        }
    }

    @Test
    void leavesEveryFileOfAMovePackageLineMatchingItsFolder(@TempDir Path directory) throws IOException {
        for (Scenario scenario : answeredWith(Answer.MovedToPackage.class)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);

            new ChangeApplier(new NioFileStore()).apply(((Answer.MovedToPackage) inside.answer()).changes());

            for (var source : filesUnder(root).entrySet()) {
                Path relative = root.relativize(source.getKey());
                if (!relative.toString().matches("(\\w+/)?src/(main|test)/java/.*")
                        || relative.endsWith("module-info.java")) {
                    continue;
                }
                Path folder = relative.getParent();
                String expected =
                        sourceFolderOf(relative).relativize(folder).toString().replace('/', '.');
                assertThat(source.getValue())
                        .as(scenario.name() + ": " + relative)
                        .startsWith("package " + expected + ";\n");
            }
        }
    }

    @Test
    void refusesForEachReasonOfThePortOnAnInline() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.Inline)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NOT_INLINABLE,
                        LanguageServerErrorKey.NOT_INLINABLE,
                        LanguageServerErrorKey.NOT_INLINABLE,
                        LanguageServerErrorKey.NOT_INLINABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnACreationOfAType() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.CreateType)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NOT_CREATABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnACreationOfAPackageInfo() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.CreatePackageInfo)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NOT_CREATABLE,
                        LanguageServerErrorKey.NOT_CREATABLE,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void refusesForEachReasonOfThePortOnAReferences() {
        assertThat(answeredWith(Answer.Refused.class).stream()
                        .filter(scenario -> scenario.request() instanceof Request.References)
                        .map(scenario -> ((Answer.Refused) scenario.answer()).key()))
                .containsExactlyInAnyOrder(
                        LanguageServerErrorKey.FILE_OUTSIDE_PROJECT,
                        LanguageServerErrorKey.NO_SUCH_SYMBOL,
                        LanguageServerErrorKey.NO_SUCH_SYMBOL,
                        LanguageServerErrorKey.NO_SUCH_SYMBOL,
                        LanguageServerErrorKey.NOT_READY);
    }

    @Test
    void holdsOnlyRelativeJavaSourcesTheSettingsOfTheImportsAndRelativeRequests() {
        for (Scenario scenario : ALL) {
            assertThat(scenario.files().keySet())
                    .as(scenario.name())
                    .isNotEmpty()
                    .allSatisfy(file -> {
                        assertThat(file.isAbsolute()).isFalse();
                        assertThat(file.toString())
                                .matches("(\\w+/)?src/(main|test)/java/.*\\.java|src/main/resources/.*"
                                        + "|src/main/other/.*\\.java"
                                        + "|\\.vscode/settings\\.json|\\.settings/org\\.eclipse\\.jdt\\.ui\\.prefs");
                    });
            assertThat(scenario.request().file().isAbsolute())
                    .as(scenario.name())
                    .isFalse();
        }
    }

    @Test
    void asksAboutAFileOfTheProjectExceptWhenTheFileIsOutsideItMissingOrAFolder() {
        for (Scenario scenario : ALL) {
            if (scenario.request() instanceof Request.ProjectDiagnostics) {
                continue;
            }
            Path file = scenario.request().file();
            Optional<LanguageServerErrorKey> refusal =
                    scenario.answer() instanceof Answer.Refused refused ? Optional.of(refused.key()) : Optional.empty();

            if (refusal.equals(Optional.of(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT))) {
                assertThat(file.normalize().startsWith(".."))
                        .as(scenario.name())
                        .isTrue();
            } else if (refusal.equals(Optional.of(LanguageServerErrorKey.FILE_MISSING))) {
                assertThat(file.normalize().startsWith(".."))
                        .as(scenario.name())
                        .isFalse();
                assertThat(scenario.files()).as(scenario.name()).doesNotContainKey(file);
            } else if (refusal.equals(Optional.of(LanguageServerErrorKey.NOT_A_FILE))) {
                assertThat(scenario.files().keySet())
                        .as(scenario.name())
                        .anyMatch(source -> source.startsWith(file) && !source.equals(file));
            } else if (scenario.request() instanceof Request.CreateType
                    || scenario.request() instanceof Request.CreatePackageInfo) {
                assertThat(scenario.files()).as(scenario.name()).doesNotContainKey(file);
            } else {
                assertThat(scenario.files()).as(scenario.name()).containsKey(file);
            }
        }
    }

    @Test
    void keepsEveryDiagnosticInsideItsFile() {
        for (Scenario scenario : answeredWith(Answer.Diagnosed.class)) {
            Path file = scenario.request().file();
            List<Diagnostic> diagnostics = ((Answer.Diagnosed) scenario.answer()).diagnostics();

            for (Diagnostic diagnostic : diagnostics) {
                String line = lineOf(scenario, file, diagnostic.position().line());
                assertThat(diagnostic.position().column()).as(scenario.name()).isLessThan(line.length());
            }
        }
    }

    @Test
    void answersOnlyJavaFilesOfTheProjectThatHaveAProblemOnceEachInTheOrderOfThePaths() {
        for (Scenario scenario : answeredWith(Answer.ProjectDiagnosed.class)) {
            var answered = ((Answer.ProjectDiagnosed) scenario.answer()).files();
            List<Path> paths = answered.stream().map(DiagnosedFile::file).toList();

            assertThat(paths).as(scenario.name()).isSorted().doesNotHaveDuplicates();
            assertThat(scenario.files().keySet()).as(scenario.name()).containsAll(paths);
            assertThat(paths)
                    .as(scenario.name())
                    .allSatisfy(file -> assertThat(file.toString()).endsWith(".java"));
            assertThat(answered)
                    .as(scenario.name())
                    .allSatisfy(file -> assertThat(file.diagnostics()).isNotEmpty());
        }
    }

    @Test
    void keepsTheDiagnosticsOfTheWholeProjectInsideTheirFiles() {
        for (Scenario scenario : answeredWith(Answer.ProjectDiagnosed.class)) {
            for (DiagnosedFile file : ((Answer.ProjectDiagnosed) scenario.answer()).files()) {
                for (Diagnostic diagnostic : file.diagnostics()) {
                    assertThat(diagnostic.position().column())
                            .as(scenario.name() + " " + file.file())
                            .isLessThan(lineOf(
                                            scenario,
                                            file.file(),
                                            diagnostic.position().line())
                                    .length());
                }
            }
        }
    }

    @Test
    void showsACleanFileAndAFileWithOneError() {
        Scenario clean = ALL.get(0);
        Scenario broken = ALL.get(1);

        assertThat(((Answer.Diagnosed) clean.answer()).diagnostics()).isEmpty();
        assertThat(((Answer.Diagnosed) broken.answer()).diagnostics())
                .extracting(Diagnostic::severity)
                .containsExactly(Diagnostic.Severity.ERROR);
    }

    @Test
    void showsAFileWithOnlyAWarningAtTheNameOfTheVariable() {
        Scenario sloppy = ALL.get(2);
        Diagnostic warning = ((Answer.Diagnosed) sloppy.answer()).diagnostics().getFirst();

        assertThat(((Answer.Diagnosed) sloppy.answer()).diagnostics()).hasSize(1);
        assertThat(warning.severity()).isEqualTo(Diagnostic.Severity.WARNING);
        assertThat(identifierAt(sloppy, sloppy.request().file(), warning.position()))
                .isEqualTo("unused");
    }

    /**
     * What a rename answer holds, whatever the server cuts its edits like (jdtls gives one edit per file, from the
     * first occurrence to the last, repeating the code between them): it asks for a symbol, each edit of a file is in
     * the file, starts on that symbol and has the new name as its text start. What the answer does is the business of
     * the next test.
     */
    @Test
    void startsEveryRenameOnTheSymbolAndGivesEditsThatStartWhereItIsAndFitTheirFile() {
        for (Scenario scenario : symbolRenames()) {
            Request.Rename request = (Request.Rename) scenario.request();
            String symbol = identifierAt(scenario, request.file(), request.position());
            List<FileChange> changes =
                    ((Answer.Renamed) scenario.answer()).changes().changes();

            assertThat(symbol).as(scenario.name()).isNotEmpty().isNotEqualTo(request.newName());
            changes.stream()
                    .filter(EditFile.class::isInstance)
                    .map(EditFile.class::cast)
                    .forEach(change -> change.edits().forEach(edit -> {
                        assertThat(isInsideItsFile(scenario, change, edit))
                                .as(scenario.name())
                                .isTrue();
                        assertThat(identifierAt(
                                        scenario, change.file(), edit.range().start()))
                                .as(scenario.name())
                                .isEqualTo(symbol);
                        assertThat(edit.newText()).as(scenario.name()).startsWith(request.newName());
                    }));
        }
    }

    @Test
    void startsTheRefusedRenamesWhereTheirReasonIs() {
        Scenario noSymbol = ALL.stream()
                .filter(scenario -> scenario.name().equals("rename-where-there-is-no-symbol"))
                .findFirst()
                .orElseThrow();
        Scenario invalidName = ALL.stream()
                .filter(scenario -> scenario.name().equals("rename-to-an-invalid-name"))
                .findFirst()
                .orElseThrow();
        Request.Rename onNothing = (Request.Rename) noSymbol.request();
        Request.Rename onASymbol = (Request.Rename) invalidName.request();

        assertThat(identifierAt(noSymbol, onNothing.file(), onNothing.position()))
                .isEmpty();
        assertThat(identifierAt(invalidName, onASymbol.file(), onASymbol.position()))
                .isNotEmpty();
        assertThat(Character.isJavaIdentifierStart(onASymbol.newName().charAt(0)))
                .isFalse();
    }

    @Test
    void leavesNoWholeWordOfTheOldNameOnceTheRenameIsApplied(@TempDir Path directory) throws IOException {
        for (Scenario scenario : symbolRenames()) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            Request.Rename request = (Request.Rename) scenario.request();
            String oldName = identifierAt(scenario, request.file(), request.position());
            Pattern oldWord = wholeWord(oldName);

            new ChangeApplier(new NioFileStore()).apply(((Answer.Renamed) inside.answer()).changes());

            try (Stream<Path> written = Files.walk(root)) {
                List<Path> sources = written.filter(Files::isRegularFile).toList();
                assertThat(sources).as(scenario.name()).isNotEmpty();
                for (Path source : sources) {
                    assertThat(oldWord.matcher(Files.readString(source)).find())
                            .as(scenario.name() + " in " + source)
                            .isFalse();
                }
            }
        }
    }

    @Test
    void turnsEveryFileIntoItsSourceWithTheWholeWordOfTheOldNameReplacedByTheNewOne(@TempDir Path directory)
            throws IOException {
        for (Scenario scenario : symbolRenames()) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            Request.Rename request = (Request.Rename) scenario.request();
            String oldName = identifierAt(scenario, request.file(), request.position());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Renamed) inside.answer()).changes());

            assertThat(filesUnder(root))
                    .as(scenario.name())
                    .isEqualTo(expectedAfter(inside, oldName, request.newName()));
        }
    }

    @Test
    void namesEveryScenarioOnce() {
        assertThat(new HashSet<>(ALL.stream().map(Scenario::name).toList())).hasSameSizeAs(ALL);
    }

    /** The import lines of a source, from the first to the last, blank lines between them included. */
    private static List<String> importBlock(String source) {
        List<String> lines = List.of(source.split("\n", -1));
        int first = IntStream.range(0, lines.size())
                .filter(index -> lines.get(index).startsWith("import "))
                .findFirst()
                .orElseThrow();
        int last = IntStream.range(0, lines.size())
                .filter(index -> lines.get(index).startsWith("import "))
                .max()
                .orElseThrow();

        return lines.subList(first, last + 1);
    }

    /**
     * The block the project keeps (open-java-format, Checkstyle {@code AvoidStarImport}): the static imports in ASCII
     * order, a blank line, then all the others in ASCII order, with no group of its own for {@code java} or {@code org}.
     */
    private static List<String> inTheOrderOfTheProject(List<String> block) {
        List<String> statics = block.stream()
                .filter(line -> line.startsWith("import static "))
                .sorted()
                .toList();
        List<String> others = block.stream()
                .filter(line -> line.startsWith("import ") && !line.startsWith("import static "))
                .sorted()
                .toList();
        List<String> ordered = new ArrayList<>(statics);
        if (!statics.isEmpty() && !others.isEmpty()) {
            ordered.add("");
        }
        ordered.addAll(others);

        return ordered;
    }

    /** The scenarios of a project whose {@code .vscode/settings.json} is the one of this repository. */
    private static List<Scenario> followingTheConventionOfTheRepository(Class<? extends Answer> answer) {
        return answeredWith(answer).stream()
                .filter(scenario -> Scenarios.REPOSITORY_IMPORT_SETTINGS.equals(
                        scenario.files().get(Path.of(".vscode/settings.json"))))
                .toList();
    }

    @Test
    void leavesTheImportsOfAnOrganizedFileInTheOrderOfTheProjectWithoutAnyStar(@TempDir Path directory)
            throws IOException {
        assertThat(followingTheConventionOfTheRepository(Answer.Organized.class))
                .isNotEmpty();
        for (Scenario scenario : followingTheConventionOfTheRepository(Answer.Organized.class)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);

            new ChangeApplier(new NioFileStore()).apply(((Answer.Organized) inside.answer()).changes());

            String organized = Files.readString(inside.request().file());
            if (organized.lines().noneMatch(line -> line.startsWith("import "))) {
                // Every import was unused and is gone: there is no block left to keep in order.
                continue;
            }
            List<String> block = importBlock(organized);
            assertThat(block).as(scenario.name()).isEqualTo(inTheOrderOfTheProject(block));
            assertThat(block).as(scenario.name()).noneMatch(line -> line.endsWith(".*;"));
        }
    }

    @Test
    void declaresTheNameAskedForAndUsesItInPlaceOfTheSelectedExpression(@TempDir Path directory) throws IOException {
        for (Scenario scenario : answeredWith(Answer.Extracted.class)) {
            if (!(scenario.request() instanceof Request.ExtractVariable)) {
                continue;
            }
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.ExtractVariable) inside.request();
            String expression = selected(Files.readString(request.file()), request.selection());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Extracted) inside.answer()).changes());

            assertThat(Files.readString(request.file()))
                    .as(scenario.name())
                    .contains(" " + request.name() + " = " + expression + ";")
                    .contains(" = " + request.name() + ";");
        }
    }

    @Test
    void declaresTheMethodWithTheNameAskedForAndCallsItWhereTheSelectionWas(@TempDir Path directory)
            throws IOException {
        List<Scenario> extractions = answeredWith(Answer.Extracted.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.ExtractMethod)
                .toList();
        assertThat(extractions).hasSize(4);
        for (Scenario scenario : extractions) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.ExtractMethod) inside.request();

            new ChangeApplier(new NioFileStore()).apply(((Answer.Extracted) inside.answer()).changes());

            assertThat(Files.readString(request.file()))
                    .as(scenario.name())
                    .containsPattern("\\b" + request.name() + "\\([a-z]*\\);")
                    .containsPattern("private \\w+(\\[\\])? " + request.name() + "\\(");
        }
    }

    @Test
    void declaresTheConstantWithTheNameAskedForAndUsesItInPlaceOfTheSelectedExpression(@TempDir Path directory)
            throws IOException {
        List<Scenario> extractions = answeredWith(Answer.Extracted.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.ExtractConstant)
                .toList();
        assertThat(extractions).hasSize(1);
        for (Scenario scenario : extractions) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.ExtractConstant) inside.request();
            String expression = selected(Files.readString(request.file()), request.selection());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Extracted) inside.answer()).changes());

            assertThat(Files.readString(request.file()))
                    .as(scenario.name())
                    .contains(" static final String " + request.name() + " = " + expression + ";")
                    .contains("(" + request.name() + " + ");
        }
    }

    @Test
    void declaresTheFieldWithTheNameAskedForAssignsItAndUsesItInPlaceOfTheSelectedExpression(@TempDir Path directory)
            throws IOException {
        List<Scenario> extractions = answeredWith(Answer.Extracted.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.ExtractField)
                .toList();
        assertThat(extractions).hasSize(1);
        for (Scenario scenario : extractions) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.ExtractField) inside.request();
            String expression = selected(Files.readString(request.file()), request.selection());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Extracted) inside.answer()).changes());

            assertThat(Files.readString(request.file()))
                    .as(scenario.name())
                    .contains("    private String " + request.name() + ";")
                    .contains("        " + request.name() + " = " + expression + ";")
                    .contains("(" + request.name() + " + ");
        }
    }

    @Test
    void createsTheFileOfTheMovedTypeInItsPackageAndTakesTheTypeOutOfItsSource(@TempDir Path directory)
            throws IOException {
        List<Scenario> moves = answeredWith(Answer.Moved.class);
        assertThat(moves).hasSize(4);
        for (Scenario scenario : moves) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.MoveTypeToFile) inside.request();
            Path created = ((FileChange.CreateFile) ((Answer.Moved) inside.answer())
                            .changes().changes().stream()
                                    .filter(FileChange.CreateFile.class::isInstance)
                                    .findFirst()
                                    .orElseThrow())
                    .file();
            String type = created.getFileName().toString().replace(".java", "");

            new ChangeApplier(new NioFileStore()).apply(((Answer.Moved) inside.answer()).changes());

            assertThat(created.getParent())
                    .as(scenario.name())
                    .isEqualTo(request.file().getParent());
            assertThat(Files.readString(created))
                    .as(scenario.name())
                    .startsWith("package demo;\n\npublic class " + type + " {")
                    .endsWith("}");
            assertThat(Files.readString(request.file())).as(scenario.name()).doesNotContain("class " + type + " {");
        }
    }

    @Test
    void startsEveryMoveInTheTypeItMoves() {
        for (Scenario scenario : answeredWith(Answer.Moved.class)) {
            var request = (Request.MoveTypeToFile) scenario.request();
            String type = ((FileChange.CreateFile) ((Answer.Moved) scenario.answer())
                            .changes().changes().stream()
                                    .filter(FileChange.CreateFile.class::isInstance)
                                    .findFirst()
                                    .orElseThrow())
                    .file()
                    .getFileName()
                    .toString()
                    .replace(".java", "");
            String[] lines = scenario.files().get(request.file()).split("\n", -1);
            int declaration = IntStream.range(0, lines.length)
                    .filter(line -> lines[line].matches(".* class " + type + " \\{"))
                    .findFirst()
                    .orElseThrow();
            int end = IntStream.range(declaration, lines.length)
                    .filter(line ->
                            lines[line].equals(lines[declaration].substring(0, lines[declaration].indexOf('p')) + "}"))
                    .findFirst()
                    .orElseThrow();

            assertThat(request.position().line()).as(scenario.name()).isBetween(declaration, end);
        }
    }

    @Test
    void createsTheFileOfTheKindAskedInThePackageOfItsFolderWithNoComment(@TempDir Path directory) throws IOException {
        List<Scenario> creations = answeredWith(Answer.Created.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.CreateType)
                .toList();
        assertThat(creations).hasSize(7);
        for (Scenario scenario : creations) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            var request = (Request.CreateType) inside.request();
            Path sources = root.resolve("src/main/java");
            Files.createDirectories(request.file().getParent());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Created) inside.answer()).changes());

            String folder = sources.relativize(request.file().getParent()).toString();
            String packageLine = folder.isEmpty() ? "" : "package " + folder.replace('/', '.') + ";\n\n";
            String name = request.file().getFileName().toString().replace(".java", "");
            assertThat(Files.readString(request.file()))
                    .as(scenario.name())
                    .startsWith(packageLine + "public " + request.kind().keyword() + " " + name)
                    .endsWith("}\n")
                    .doesNotContain("/*")
                    .doesNotContain("//")
                    .doesNotContain("\t")
                    .doesNotContain("$");
        }
    }

    @Test
    void createsAPackageInfoThatHoldsTheAnnotationAndThePackageOfItsFolderAndNothingElse(@TempDir Path directory)
            throws IOException {
        List<Scenario> creations = answeredWith(Answer.Created.class).stream()
                .filter(scenario -> scenario.request() instanceof Request.CreatePackageInfo)
                .toList();
        assertThat(creations).hasSize(3);
        for (Scenario scenario : creations) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            Path file = inside.request().file();
            Files.createDirectories(file.getParent());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Created) inside.answer()).changes());

            String folder =
                    root.resolve("src/main/java").relativize(file.getParent()).toString();
            assertThat(Files.readString(file))
                    .as(scenario.name())
                    .isEqualTo("@org.jspecify.annotations.NullMarked\npackage " + folder.replace('/', '.') + ";\n");
        }
    }

    /** The text of a range inside one line. */
    private static String selected(String text, Range range) {
        String line = text.lines().toList().get(range.start().line());

        return line.substring(range.start().column(), range.end().column());
    }

    @Test
    void startsTheFilesThatNeedNothingInTheOrderOfTheProjectWithoutAnyStar() {
        assertThat(followingTheConventionOfTheRepository(Answer.AlreadyOrganized.class))
                .isNotEmpty();
        for (Scenario scenario : followingTheConventionOfTheRepository(Answer.AlreadyOrganized.class)) {
            List<String> block =
                    importBlock(scenario.files().get(scenario.request().file()));

            assertThat(block).as(scenario.name()).isNotEmpty().isEqualTo(inTheOrderOfTheProject(block));
            assertThat(block).as(scenario.name()).noneMatch(line -> line.endsWith(".*;"));
        }
    }

    @Test
    void changesTheImportsOfTheUntidyFileThatTheOrganizeScenarioAsksAbout() {
        Scenario untidy = Scenarios.ORGANIZE_IMPORTS;
        List<String> before = importBlock(untidy.files().get(untidy.request().file()));

        assertThat(before).isNotEqualTo(inTheOrderOfTheProject(before));
    }

    @Test
    void importsMoreThanTheDefaultThresholdOfOnePackageAndOfOneTypeInTheFileThatMustStayExplicit() {
        Scenario wide = Scenarios.ORGANIZE_IMPORTS_KEEPS_EXPLICIT_IMPORTS;
        List<String> block = importBlock(wide.files().get(wide.request().file()));

        // jdtls collapses 99 imports of one package into a star by default
        // (java.sources.organizeImports.starThreshold).
        assertThat(block.stream().filter(line -> line.startsWith("import demo.many.")))
                .hasSizeGreaterThan(99);
        assertThat(block.stream().filter(line -> line.startsWith("import static demo.many.Constants.")))
                .hasSizeGreaterThan(99);
    }

    /** What an inline is asked on: the name of the variable, the method or the constant. */
    private static String inlined(Scenario scenario) {
        var request = (Request.Inline) scenario.request();

        return identifierAt(scenario, request.file(), request.position());
    }

    private static int occurrencesOf(String name, Map<Path, String> files) {
        Pattern word = wholeWord(name);

        return files.values().stream()
                .mapToInt(source -> (int) word.matcher(source).results().count())
                .sum();
    }

    @Test
    void startsEveryInlineOnTheNameOfAVariableAMethodOrAConstant() {
        List<Scenario> inlines = answeredWith(Answer.Inlined.class);

        assertThat(inlines).hasSize(6);
        assertThat(inlines.stream().map(ScenariosTest::inlined))
                .containsExactly("vat", "vat", "handling", "handling", "VAT", "VAT");
    }

    @Test
    void startsTheRefusedInlinesOnWhatTheyAreRefusedFor() {
        assertThat(inlined(Scenarios.INLINE_WHERE_THERE_IS_NOTHING_TO_INLINE)).isEmpty();
        assertThat(inlined(Scenarios.INLINE_A_VARIABLE_ASSIGNED_TWICE)).isEqualTo("rate");
        assertThat(inlined(Scenarios.INLINE_A_RECURSIVE_METHOD)).isEqualTo("countdown");
        assertThat(inlined(Scenarios.INLINE_AN_ABSTRACT_METHOD)).isEqualTo("apply");
    }

    @Test
    void leavesNeitherTheDeclarationNorAUseOfWhatIsInlinedFromItsDeclarationOrFromAUseOfAVariable(
            @TempDir Path directory) throws IOException {
        for (Scenario scenario : List.of(
                Scenarios.INLINE_A_LOCAL_VARIABLE,
                Scenarios.INLINE_A_LOCAL_VARIABLE_FROM_ONE_OF_ITS_USES,
                Scenarios.INLINE_A_METHOD,
                Scenarios.INLINE_A_CONSTANT)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);

            new ChangeApplier(new NioFileStore()).apply(((Answer.Inlined) inside.answer()).changes());

            assertThat(occurrencesOf(inlined(scenario), filesUnder(root)))
                    .as(scenario.name())
                    .isZero();
        }
    }

    @Test
    void keepsTheDeclarationAndInlinesOnlyTheCallOrTheUseItIsAskedOn(@TempDir Path directory) throws IOException {
        for (Scenario scenario :
                List.of(Scenarios.INLINE_ONE_CALL_OF_A_METHOD, Scenarios.INLINE_ONE_USE_OF_A_CONSTANT)) {
            Path root = Files.createTempDirectory(directory, "project");
            Scenario inside = scenario.inside(root);
            inside.writeProject(root);
            int before = occurrencesOf(inlined(scenario), inside.files());

            new ChangeApplier(new NioFileStore()).apply(((Answer.Inlined) inside.answer()).changes());

            assertThat(occurrencesOf(inlined(scenario), filesUnder(root)))
                    .as(scenario.name())
                    .isEqualTo(before - 1);
        }
    }

    /** The name of the symbol a references scenario is asked about: the identifier at the position of its request. */
    private static String referenced(Scenario scenario) {
        var request = (Request.References) scenario.request();

        return identifierAt(scenario, request.file(), request.position());
    }

    /** Whether the name starts at the position, possibly after the packages of a qualified name ({@code demo.Ledger}). */
    private static boolean namesAt(Scenario scenario, Path file, Position position, String name) {
        String rest = lineOf(scenario, file, position.line()).substring(position.column());

        return Pattern.compile("^([a-z][a-z0-9]*\\.)*" + Pattern.quote(name) + "(?![\\p{L}\\p{N}_$])")
                .matcher(rest)
                .find();
    }

    @Test
    void startsEveryReferencesOnTheNameOfATypeAMethodAFieldOrAVariable() {
        List<Scenario> references = answeredWith(Answer.Referenced.class);

        assertThat(references.stream().map(ScenariosTest::referenced))
                .containsExactly("Ledger", "deposit", "balance", "fee", "unused");
    }

    @Test
    void startsTheRefusedReferencesWhereTheirReasonIs() {
        assertThat(referenced(Scenarios.REFERENCES_WHERE_THERE_IS_NO_SYMBOL)).isEmpty();
        String comment = lineOf(
                Scenarios.REFERENCES_FROM_A_COMMENT,
                Scenarios.REFERENCES_FROM_A_COMMENT.request().file(),
                ((Request.References) Scenarios.REFERENCES_FROM_A_COMMENT.request())
                        .position()
                        .line());
        assertThat(comment).contains("//");
        assertThat(comment.indexOf("//"))
                .isLessThan(((Request.References) Scenarios.REFERENCES_FROM_A_COMMENT.request())
                        .position()
                        .column());
    }

    @Test
    void startsTheReferencesOfATypeThatDoesNotResolveOnItsNameWhichNoFileOfTheProjectDeclares() {
        Scenario scenario = Scenarios.REFERENCES_OF_A_TYPE_THAT_DOES_NOT_RESOLVE;

        assertThat(identifierAt(
                        scenario, scenario.request().file(), ((Request.References) scenario.request()).position()))
                .isEqualTo("Gone");
        assertThat(scenario.files().values())
                .noneMatch(source -> source.matches("(?s).*\\b(class|interface|enum|record) Gone\\b.*"));
    }

    @Test
    void putsEveryLocationOnTheNameOfTheSymbolInAFileOfTheProject() {
        for (Scenario scenario : answeredWith(Answer.Referenced.class)) {
            var found = ((Answer.Referenced) scenario.answer()).locations();
            for (var location : Stream.concat(found.declarations().stream(), found.references().stream())
                    .toList()) {
                assertThat(scenario.files()).as(scenario.name()).containsKey(location.file());
                assertThat(namesAt(scenario, location.file(), location.position(), referenced(scenario)))
                        .as("%s: %s", scenario.name(), location)
                        .isTrue();
            }
        }
    }

    @Test
    void showsReferencesInAnotherPackageAndInATestSource() {
        var type = ((Answer.Referenced) Scenarios.REFERENCES_OF_A_TYPE.answer()).locations();

        assertThat(type.references().stream().map(location -> location.file().toString()))
                .contains("src/main/java/demo/app/Bank.java", "src/test/java/demo/LedgerTest.java");
    }

    @Test
    void listsTheDeclarationOnlyWhereItIsAsked() {
        for (Scenario scenario : answeredWith(Answer.Referenced.class)) {
            var request = (Request.References) scenario.request();
            var found = ((Answer.Referenced) scenario.answer()).locations();

            assertThat(found.declarations()).as(scenario.name()).hasSize(request.includeDeclaration() ? 1 : 0);
        }
        assertThat(answeredWith(Answer.Referenced.class).stream()
                        .filter(scenario -> ((Request.References) scenario.request()).includeDeclaration()))
                .containsExactly(Scenarios.REFERENCES_OF_A_METHOD_WITH_ITS_DECLARATION);
    }

    @Test
    void leavesTheCallsOfTheAccessorsOutOfTheReferencesOfAField() {
        var field = ((Answer.Referenced) Scenarios.REFERENCES_OF_A_FIELD_WITHOUT_ITS_ACCESSORS.answer()).locations();
        var source = Scenarios.REFERENCES_OF_A_FIELD_WITHOUT_ITS_ACCESSORS.files();

        assertThat(source.values()).anyMatch(text -> text.contains(".getBalance()"));
        assertThat(field.references())
                .extracting(location -> location.file().toString())
                .containsOnly("src/main/java/demo/Ledger.java");
    }

    @Test
    void showsASymbolNothingUses() {
        assertThat(((Answer.Referenced) Scenarios.REFERENCES_OF_A_SYMBOL_NOTHING_USES.answer()).locations())
                .isEqualTo(new ReferenceLocations(List.of(), List.of()));
    }
}

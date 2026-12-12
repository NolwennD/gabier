package eu.gabier.editing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import eu.gabier.shared.error.domain.ErrorStatus;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LanguageServerExceptionTest {

    private static final Path FILE = Path.of("/project/src/A.java");

    @Test
    void givesTheKeyThatReportsAreMappedFrom() {
        assertThat(Arrays.stream(LanguageServerErrorKey.values()).map(LanguageServerErrorKey::get))
                .containsExactly(
                        "language-server-ambiguous-imports",
                        "language-server-empty-package",
                        "language-server-file-missing",
                        "language-server-file-outside-project",
                        "language-server-invalid-name",
                        "language-server-member-not-movable",
                        "language-server-no-such-parameter",
                        "language-server-no-such-symbol",
                        "language-server-no-such-target",
                        "language-server-not-applicable",
                        "language-server-not-creatable",
                        "language-server-not-inlinable",
                        "language-server-not-extractable",
                        "language-server-not-a-file",
                        "language-server-not-movable",
                        "language-server-not-movable-to-package",
                        "language-server-not-ready",
                        "language-server-request-failed",
                        "language-server-signature-not-changeable",
                        "language-server-unresolved-imports");
    }

    @Test
    void saysThatTheServerIsStillImportingTheProject() {
        LanguageServerException exception = LanguageServerException.notReady();

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_READY);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEmpty();
        assertThat(exception).hasMessage("The language server is still importing the project: try again later");
    }

    @Test
    void saysThatTheServerFailedOnTheRequestWithItsCodeAndItsMessage() {
        LanguageServerException exception = LanguageServerException.requestFailed(-32603, "Internal error.");

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.REQUEST_FAILED);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("code", "-32603"));
        assertThat(exception)
                .hasMessage("The language server failed on the request, with its error -32603: Internal error.");
        assertThat(exception).hasNoCause();
    }

    @Test
    void keepsWhatTheServerFailedWithAsTheCauseOfItsFailure() {
        var failure = new IllegalStateException("what the server answered");

        LanguageServerException exception = LanguageServerException.requestFailed(-32603, "Internal error.", failure);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.REQUEST_FAILED);
        assertThat(exception).hasCause(failure);
    }

    @Test
    void saysWhichPositionHoldsNoSymbol() {
        LanguageServerException exception = LanguageServerException.noSuchSymbol(FILE, new Position(4, 7));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_SYMBOL);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7"));
        assertThat(exception).hasMessage("There is no symbol at 4:7 in " + FILE);
    }

    @Test
    void saysWhichSelectionCannotBeExtracted() {
        LanguageServerException exception =
                LanguageServerException.notExtractable(FILE, new Range(new Position(4, 7), new Position(5, 2)));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_EXTRACTABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(
                        Map.of("file", FILE.toString(), "line", "4", "column", "7", "endLine", "5", "endColumn", "2"));
        assertThat(exception)
                .hasMessage("The selection 4:7-5:2 of " + FILE
                        + " cannot be extracted: it is not an expression or statements that can be extracted here");
    }

    @Test
    void saysWhichTypeCannotBeMovedToAFileOfItsOwn() {
        LanguageServerException exception = LanguageServerException.notMovable(FILE, new Position(4, 7));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_MOVABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7"));
        assertThat(exception)
                .hasMessage("No nested type at 4:7 in " + FILE + " can be moved to a file of its own: the position is"
                        + " outside any type, the type is a top-level type, or a file of its name exists in its"
                        + " package");
    }

    @Test
    void saysWhichPositionHoldsNothingTheServerCanInline() {
        LanguageServerException exception = LanguageServerException.notInlinable(FILE, new Position(4, 7));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_INLINABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7"));
        assertThat(exception)
                .hasMessage("Nothing at 4:7 in " + FILE + " can be inlined: the position is not on a local variable,"
                        + " a method or a constant, or the server refuses it (a variable assigned more than once, a"
                        + " method that is recursive or abstract, a declaration that nothing uses)");
    }

    @Test
    void saysWhichActionOfWhichRangeHasNoEdit() {
        LanguageServerException exception = LanguageServerException.notApplicable(
                FILE, new Range(new Position(3, 17), new Position(4, 22)), "Change signature for 'names'");

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_APPLICABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of(
                        "file",
                        FILE.toString(),
                        "line",
                        "3",
                        "column",
                        "17",
                        "endLine",
                        "4",
                        "endColumn",
                        "22",
                        "title",
                        "Change signature for 'names'"));
        assertThat(exception)
                .hasMessage("The action \"Change signature for 'names'\" on 3:17-4:22 of " + FILE + " cannot be"
                        + " applied: the language server gives no edit for it (it is a command for an editor, such as a"
                        + " dialog to fill in, or it changes nothing)");
    }

    @Test
    void saysThatNoPackageInfoCanBeCreatedWhere() {
        LanguageServerException exception = LanguageServerException.notCreatablePackageInfo(FILE);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_CREATABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString()));
        assertThat(exception)
                .hasMessage("A package-info.java cannot be created in " + FILE + ": the file is outside every source"
                        + " folder of the project, or in the default package (there is no package to describe)");
    }

    @Test
    void saysWhichKindOfTypeTheServerCannotCreateWhere() {
        LanguageServerException exception = LanguageServerException.notCreatable(FILE, TypeKind.RECORD);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_CREATABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "kind", "record"));
        assertThat(exception)
                .hasMessage("A record cannot be created in " + FILE + ": the file is outside every source folder of"
                        + " the project, or the Java level of the project has no such type");
    }

    @Test
    void saysThatNoSignatureCanBeChangedOutsideADeclarationWhenTheServerSaidNothing() {
        LanguageServerException exception =
                LanguageServerException.signatureNotChangeable(FILE, new Position(4, 7), null);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7"));
        assertThat(exception)
                .hasMessage("The signature of the method at 4:7 in " + FILE + " cannot be changed: the position is not"
                        + " in the declaration of a method (its"
                        + " name, its parameters or its return"
                        + " type), or the language server gives no"
                        + " reason");
    }

    @Test
    void relaysWhatTheServerSaidOfASignatureItDoesNotChange() {
        LanguageServerException exception = LanguageServerException.signatureNotChangeable(
                FILE, new Position(4, 7), "Duplicate parameter name: 'a'.");

        assertThat(exception.parameters()).containsEntry("reason", "Duplicate parameter name: 'a'.");
        assertThat(exception)
                .hasMessage("The signature of the method at 4:7 in " + FILE + " cannot be changed: the language server"
                        + " says: Duplicate parameter name: 'a'.");
    }

    @Test
    void doesNotBlameThePositionWhenTheServerFoundTheMethodAndGaveNoChange() {
        LanguageServerException exception = LanguageServerException.signatureLeftUnchanged(FILE, new Position(4, 7));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.SIGNATURE_NOT_CHANGEABLE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7"));
        assertThat(exception)
                .hasMessage("The signature of the method at 4:7 in " + FILE + " cannot be changed: the language server"
                        + " found the method, but gives no change for it and no reason");
    }

    @Test
    void namesTheParametersAMethodHasWhenTheListKeepsOneItDoesNotHave() {
        LanguageServerException exception =
                LanguageServerException.noSuchParameter(FILE, new Position(4, 7), "c", List.of("a", "b"));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_PARAMETER);
        assertThat(exception.parameters())
                .isEqualTo(
                        Map.of("file", FILE.toString(), "line", "4", "column", "7", "name", "c", "parameters", "a, b"));
        assertThat(exception).hasMessage("The method at 4:7 in " + FILE + " has no parameter named \"c\": it has a, b");
        assertThat(LanguageServerException.noSuchParameter(FILE, new Position(4, 7), "c", List.of()))
                .hasMessage("The method at 4:7 in " + FILE + " has no parameter named \"c\": it has none");
    }

    @Test
    void relaysWhatTheServerSaidOfAMemberItDoesNotMoveOrSaysItGaveNoReason() {
        LanguageServerException said =
                LanguageServerException.memberNotMovable(FILE, new Position(4, 7), "Destination type not found");

        assertThat(said.key()).isEqualTo(LanguageServerErrorKey.MEMBER_NOT_MOVABLE);
        assertThat(said.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(said.parameters())
                .isEqualTo(Map.of(
                        "file", FILE.toString(), "line", "4", "column", "7", "reason", "Destination type not found"));
        assertThat(said)
                .hasMessage("The member at 4:7 in " + FILE + " cannot be moved: the language server says: Destination"
                        + " type not found");

        LanguageServerException silent = LanguageServerException.memberNotMovable(FILE, new Position(4, 7), null);

        assertThat(silent.parameters()).doesNotContainKey("reason");
        assertThat(silent)
                .hasMessage("The member at 4:7 in " + FILE + " cannot be moved: the language server gives no reason");
    }

    @Test
    void namesTheVariablesAMethodCanMoveTo() {
        LanguageServerException exception =
                LanguageServerException.noSuchTarget(FILE, new Position(4, 7), "c", List.of("a", "b"));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NO_SUCH_TARGET);
        assertThat(exception.parameters())
                .isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7", "name", "c", "targets", "a, b"));
        assertThat(exception).hasMessage("The method at 4:7 in " + FILE + " cannot move to \"c\": it can move to a, b");
        assertThat(LanguageServerException.noSuchTarget(FILE, new Position(4, 7), "c", List.of()))
                .hasMessage("The method at 4:7 in " + FILE + " cannot move to \"c\": there is none");
    }

    @Test
    void namesOnceAVariableNameThatAParameterAndAFieldShare() {
        LanguageServerException exception =
                LanguageServerException.noSuchTarget(FILE, new Position(4, 7), "c", List.of("tag", "other", "tag"));

        assertThat(exception.parameters()).containsEntry("targets", "tag, other");
        assertThat(exception)
                .hasMessage("The method at 4:7 in " + FILE + " cannot move to \"c\": it can move to tag, other");
    }

    @Test
    void saysWhichFilesCannotBeMovedToWhichPackageAndWhy() {
        LanguageServerException exception = LanguageServerException.notMovableToPackage(
                List.of(FILE, Path.of("/project/src/B.java")),
                PackageName.of("demo.billing"),
                NotMovableReason.SEVERAL_SOURCE_FOLDERS);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_MOVABLE_TO_PACKAGE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of(
                        "files",
                        FILE + ", /project/src/B.java",
                        "package",
                        "demo.billing",
                        "reason",
                        "several-source-folders"));
        assertThat(exception)
                .hasMessage("Cannot move " + FILE + ", /project/src/B.java to the package demo.billing: the files are"
                        + " not all in one source folder");
    }

    @Test
    void givesEachReasonAFilesPackageCannotBeMovedItsNameAndItsSentence() {
        assertThat(Arrays.stream(NotMovableReason.values()).map(NotMovableReason::get))
                .containsExactly(
                        "already-in-package",
                        "name-taken",
                        "not-a-java-source",
                        "outside-source-folders",
                        "several-source-folders",
                        "folder-not-made",
                        "nothing-to-move");
        assertThat(Arrays.stream(NotMovableReason.values()).map(NotMovableReason::sentence))
                .containsExactly(
                        "the file is already in that package",
                        "a file of that name exists in that package",
                        "the file is not a Java source (.java)",
                        "the file is under no source folder of the project",
                        "the files are not all in one source folder",
                        "the folder of the package cannot be made",
                        "the language server has no change to make");
    }

    @Test
    void saysWhichNameIsNotAcceptedForTheSymbol() {
        LanguageServerException exception = LanguageServerException.invalidName(FILE, new Position(4, 7), "1st");

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.INVALID_NAME);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of("file", FILE.toString(), "line", "4", "column", "7", "name", "1st"));
        assertThat(exception).hasMessage("\"1st\" is not a valid name for the symbol at 4:7 in " + FILE);
    }

    @Test
    void saysWhichPackageHasNothingToRename() {
        LanguageServerException exception =
                LanguageServerException.emptyPackage(FILE, new Position(0, 9), "eu.gabier", "eu.gabier.shared");

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.EMPTY_PACKAGE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of(
                        "file", FILE.toString(),
                        "line", "0",
                        "column", "9",
                        "package", "eu.gabier",
                        "declaredPackage", "eu.gabier.shared"));
        assertThat(exception)
                .hasMessage("The package eu.gabier, the name up to the segment at 0:9 in " + FILE
                        + ", has no class of its own in its source folder, so there is nothing to rename. The segment"
                        + " at the position decides how much of the name is renamed: to rename eu.gabier.shared, the"
                        + " package of the file, put the position on its last segment and give its whole new name");
    }

    @Test
    void saysWhichFileIsNotInTheProject() {
        LanguageServerException exception = LanguageServerException.fileOutsideProject(FILE);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.FILE_OUTSIDE_PROJECT);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString()));
        assertThat(exception).hasMessage("The file " + FILE + " is not in the project of the language server");
    }

    @Test
    void saysWhichFileDoesNotExist() {
        LanguageServerException exception = LanguageServerException.fileMissing(FILE);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.FILE_MISSING);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString()));
        assertThat(exception).hasMessage("The file " + FILE + " does not exist");
    }

    @Test
    void saysWhichPathIsNotAFile() {
        LanguageServerException exception = LanguageServerException.notAFile(FILE);

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.NOT_A_FILE);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters()).isEqualTo(Map.of("file", FILE.toString()));
        assertThat(exception).hasMessage(FILE + " is not a file");
    }

    @Test
    void namesTheImportsTheServerCannotResolve() {
        LanguageServerException exception =
                LanguageServerException.unresolvedImports(FILE, List.of("com.nowhere.Missing", "org.gone.Lost"));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.UNRESOLVED_IMPORTS);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of("file", FILE.toString(), "imports", "com.nowhere.Missing, org.gone.Lost"));
        assertThat(exception)
                .hasMessage("The language server cannot resolve the imports com.nowhere.Missing, org.gone.Lost of "
                        + FILE + ": organizing them would delete them");
    }

    @Test
    void namesTheCandidatesOfEachTypeThatSeveralPackagesDeclare() {
        LanguageServerException exception = LanguageServerException.ambiguousImports(
                FILE, List.of("java.awt.List", "java.util.List", "java.sql.Date", "java.util.Date"));

        assertThat(exception.key()).isEqualTo(LanguageServerErrorKey.AMBIGUOUS_IMPORTS);
        assertThat(exception.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
        assertThat(exception.parameters())
                .isEqualTo(Map.of(
                        "file",
                        FILE.toString(),
                        "candidates",
                        "java.awt.List, java.util.List, java.sql.Date, java.util.Date"));
        assertThat(exception)
                .hasMessage("The file " + FILE + " uses types that several packages declare, so none was imported: "
                        + "List (java.awt.List, java.util.List); Date (java.sql.Date, java.util.Date)");
    }
}

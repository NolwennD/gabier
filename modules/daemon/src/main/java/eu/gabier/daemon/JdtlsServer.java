package eu.gabier.daemon;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.eclipse.lsp4j.CodeActionParams;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.WorkspaceEdit;
import org.eclipse.lsp4j.jsonrpc.services.JsonRequest;
import org.eclipse.lsp4j.services.LanguageServer;
import org.jspecify.annotations.Nullable;

/**
 * The language server of the protocol plus the requests of jdtls that are not in it: {@code java/getRefactorEdit}, the
 * edit of a refactoring that jdtls offers as a code action, asked for by its name, together with the place where the
 * client is expected to rename what the refactoring introduced; {@code java/move}; and {@code java/cleanup}.
 */
interface JdtlsServer extends LanguageServer {

    /** The edit of a refactoring; jdtls answers null when it cannot do it where it is asked. */
    @JsonRequest("java/getRefactorEdit")
    CompletableFuture<RefactorEdit> getRefactorEdit(RefactorEditParams params);

    /**
     * The signature of the method declared at the position of the params, for a change of signature; null when the
     * position is in no method declaration, and an {@code errorMessage} when jdtls does not change that one.
     */
    @JsonRequest("java/getChangeSignatureInfo")
    CompletableFuture<SignatureInfo> getChangeSignatureInfo(CodeActionParams params);

    /**
     * The clean-ups of a file, the ones of the setting {@code java.cleanup.actions} in the order of the list: one edit
     * of the whole text, none (or a null answer) when nothing changes. jdtls offers no way to name the clean-ups in the
     * request.
     */
    @JsonRequest("java/cleanup")
    CompletableFuture<WorkspaceEdit> cleanup(TextDocumentIdentifier file);

    /**
     * The edit of a move, in the same shape as a refactoring: when jdtls cannot do it, there is no edit and a message
     * (or it answers null).
     */
    @JsonRequest("java/move")
    CompletableFuture<RefactorEdit> move(MoveParams params);

    /**
     * Where the instance method at the position of the params can move: the parameters and the fields of its class that
     * jdtls takes, or why there is none.
     */
    @JsonRequest("java/getMoveDestinations")
    CompletableFuture<MoveDestinations> getMoveDestinations(MoveParams params);

    /**
     * Builds the workspace: the incremental build, which compiles what changed since the last one, so it waits for a
     * build that is running and answers only once the build is over, the problems of the files that changed published.
     * A full rebuild (cleaning first) is asked with {@code true}; the answer is the status of the build, which the
     * adapter does not read (jdtls answers null for the incremental one).
     */
    @JsonRequest("java/buildWorkspace")
    CompletableFuture<Object> buildWorkspace(boolean forceRebuild);

    /**
     * What is asked of {@code java/move}, which jdtls reads by the kind of the move: one request type for every kind
     * (LSP4J maps a method name once), so a field is null for the kinds that do not read it, and Gson leaves it out.
     *
     * @param moveKind the move: {@code moveTypeToNewFile} for a nested type, {@code moveStaticMember} and {@code
     *     moveInstanceMethod} for a member, {@code moveResource} for files
     * @param params the file and the position (an empty range) of what moves; for every kind but {@code moveResource}
     * @param updateReferences whether the references to what is moved are updated
     * @param sourceUris the files to move, as URIs; for {@code moveResource}
     * @param destination where it goes, which jdtls reads by the kind too: the URI of the folder of a package, which it
     *     must know as a package, for {@code moveResource}; the qualified name of a type for {@code moveStaticMember}; a
     *     {@link MoveTarget} for {@code moveInstanceMethod}
     */
    record MoveParams(
            String moveKind,
            @Nullable CodeActionParams params,
            boolean updateReferences,
            @Nullable List<String> sourceUris,
            @Nullable Object destination) {

        /** The move of the nested type at the position of {@code params} to a file of its own. */
        static MoveParams typeToNewFile(CodeActionParams params) {
            return new MoveParams("moveTypeToNewFile", params, true, null, null);
        }

        /** The move of the static member that encloses the position of {@code params} to the type named. */
        static MoveParams staticMember(CodeActionParams params, String type) {
            return new MoveParams("moveStaticMember", params, true, null, type);
        }

        /** What asks where the instance method at the position of {@code params} can go. */
        static MoveParams destinationsOf(CodeActionParams params) {
            return new MoveParams("moveInstanceMethod", params, true, null, null);
        }

        /** The move of the instance method at the position of {@code params} to the type of the variable. */
        static MoveParams instanceMethod(CodeActionParams params, MoveTarget target) {
            return new MoveParams("moveInstanceMethod", params, true, null, target);
        }

        /** The move of files to the package whose folder is given, the references updated. */
        static MoveParams resources(List<String> sourceUris, String destination) {
            return new MoveParams("moveResource", null, true, sourceUris, destination);
        }
    }

    /**
     * What jdtls answers to {@code java/getMoveDestinations}.
     *
     * @param errorMessage why the method does not move; no destination then
     * @param destinations the variables the method can move to, the parameters first
     */
    record MoveDestinations(
            @Nullable String errorMessage, @Nullable List<MoveTarget> destinations) {}

    /**
     * A parameter or a field whose type an instance method can move to, as jdtls describes it and reads it back.
     *
     * @param bindingKey how jdtls finds it again
     * @param name its name
     * @param type the name of its type
     * @param isField whether it is a field, and not a parameter
     * @param isSelected not used by the move
     */
    record MoveTarget(String bindingKey, String name, String type, boolean isField, boolean isSelected) {}

    /**
     * What is asked of {@code java/getRefactorEdit}.
     *
     * @param command the refactoring, for instance {@code extractVariable}
     * @param context the file and the selection the refactoring applies to
     * @param commandArguments what a refactoring that needs more than a selection reads, in its order; null for the
     *     others, and Gson leaves it out
     */
    record RefactorEditParams(
            String command,
            CodeActionParams context,
            @Nullable List<Object> commandArguments) {

        /** A refactoring that needs no more than the selection. */
        RefactorEditParams(String command, CodeActionParams context) {
            this(command, context, null);
        }
    }

    /**
     * What jdtls answers to {@code java/getChangeSignatureInfo}: the method, or why it does not change it.
     *
     * @param methodIdentifier the handle of the method, which the change is asked for with
     * @param modifier its visibility, empty for the default one
     * @param returnType its return type
     * @param methodName its name
     * @param parameters its parameters, in their order
     * @param exceptions the exceptions it throws
     * @param errorMessage why jdtls does not change the method; the other components are then absent
     */
    record SignatureInfo(
            @Nullable String methodIdentifier,
            @Nullable String modifier,
            @Nullable String returnType,
            @Nullable String methodName,
            @Nullable List<MethodParameter> parameters,
            @Nullable List<MethodException> exceptions,
            @Nullable String errorMessage) {}

    /**
     * A parameter, as jdtls reads and writes it.
     *
     * @param type its type
     * @param name its name
     * @param defaultValue what the calls get for an added parameter
     * @param originalIndex its place in the method as it is, -1 for an added one
     */
    record MethodParameter(String type, String name, String defaultValue, int originalIndex) {}

    /**
     * An exception of the {@code throws} clause, as jdtls reads and writes it.
     *
     * @param type its fully qualified name
     * @param typeHandleIdentifier the handle of the type
     */
    record MethodException(String type, String typeHandleIdentifier) {}

    /**
     * What jdtls answers: the edit, and the command the client then runs. For a refactoring that introduces a name, the
     * command is {@code java.action.rename} and its argument is where the name is in the text the edit gives.
     *
     * @param edit the edit of the refactoring
     * @param command the follow-up, none when the refactoring introduces no name
     * @param errorMessage why jdtls cannot do the refactoring, none when it can
     */
    record RefactorEdit(
            @Nullable WorkspaceEdit edit,
            @Nullable FollowUp command,
            @Nullable String errorMessage) {}

    /**
     * A command jdtls asks the client to run once it has applied the edit.
     *
     * @param command its name, {@code java.action.rename} for a rename
     * @param arguments where the rename takes place
     */
    record FollowUp(String command, List<RenamePosition> arguments) {}

    /**
     * Where the name introduced by a refactoring is, in the text after the edit.
     *
     * @param uri the file
     * @param offset where the name starts, in characters from the start of the text
     * @param length the length of the name
     */
    record RenamePosition(String uri, int offset, int length) {}
}

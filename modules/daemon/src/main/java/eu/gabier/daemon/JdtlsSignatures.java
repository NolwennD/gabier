package eu.gabier.daemon;

import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.FileChange;
import eu.gabier.editing.domain.LanguageServerException;
import eu.gabier.editing.domain.NewSignature;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.SignatureParameter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.eclipse.lsp4j.CodeActionContext;
import org.eclipse.lsp4j.CodeActionParams;
import org.eclipse.lsp4j.TextDocumentIdentifier;

/** The change of signature of {@link JdtlsLanguageServer}. The facade holds the lock. */
final class JdtlsSignatures {

    /** The place jdtls reads as that of a parameter the method does not have yet. */
    private static final int ADDED = -1;

    private final JdtlsLanguageServer server;

    JdtlsSignatures(JdtlsLanguageServer server) {
        this.server = server;
    }

    /**
     * Gives the method declared at the position the new signature. jdtls is asked for the method first
     * ({@code java/getChangeSignatureInfo}: its handle, its parameters and their places), then for the edit ({@code
     * java/getRefactorEdit} with the command {@code changeSignature}, whose arguments are, in this order: the handle,
     * whether to keep the old method as a delegate (no), the name, the visibility, the return type, the whole new list
     * of parameters, the exceptions, and whether to preview (no)). Only the list, and the return type when the new
     * signature names one, change; the rest is sent back as it came. jdtls reads the new type of a kept parameter in
     * the element of the list that has its place. An edit jdtls declines comes with no message: it shows why ({@code window/showMessage}, {@link
     * ShownErrors}), or shows nothing, as for a method in a file that has no type of its name (its {@code
     * ChangeSignatureHandler} asks for the primary type of the file).
     *
     * @throws LanguageServerException if jdtls is not ready, the file is not in its project, the list keeps a parameter
     *     the method does not have or jdtls does not change the signature
     * @throws JdtlsException if jdtls dies, does not answer in time or answers what the adapter cannot apply
     */
    ChangeSet changeSignature(Path file, Position position, NewSignature signature) {
        JdtlsSession session = server.ready();
        Path path = JdtlsProject.normalized(file);
        JdtlsProject.textInProject(session, path);
        var at = new org.eclipse.lsp4j.Position(position.line(), position.column());
        var context = new CodeActionParams(
                new TextDocumentIdentifier(path.toUri().toString()),
                new org.eclipse.lsp4j.Range(at, at),
                new CodeActionContext(List.of()));
        String change = "the change of the signature at " + position + " of " + path;
        JdtlsWatch watch = session.newWatch();
        try {
            server.prepare(session, watch);
            var method = watch.await(
                            change,
                            () -> JdtlsRequests.unlessDeclined(session.server().getChangeSignatureInfo(context)))
                    .orElseThrow(() -> LanguageServerException.signatureNotChangeable(path, position, null));
            if (method.errorMessage() != null) {
                throw LanguageServerException.signatureNotChangeable(path, position, method.errorMessage());
            }
            List<Object> arguments = List.of(
                    Objects.requireNonNull(method.methodIdentifier()),
                    false,
                    Objects.requireNonNull(method.methodName()),
                    Objects.requireNonNull(method.modifier()),
                    signature.returnType().orElse(Objects.requireNonNull(method.returnType())),
                    newList(path, position, Objects.requireNonNull(method.parameters()), signature.parameters()),
                    Objects.requireNonNull(method.exceptions()),
                    false);
            var answered = watch.await(
                    change,
                    () -> session.shownErrors()
                            .during(() -> JdtlsRequests.unlessDeclined(session.server()
                                    .getRefactorEdit(new JdtlsServer.RefactorEditParams(
                                            "changeSignature", context, arguments)))));
            var answer = answered.answer();
            var edit = answer.map(JdtlsServer.RefactorEdit::edit).orElse(null);
            List<FileChange> changes = edit == null ? List.of() : WorkspaceEdits.of(edit, JdtlsProject::textOnDisk);
            if (changes.isEmpty()) {
                String reason = answer.map(JdtlsServer.RefactorEdit::errorMessage)
                        .orElseGet(() -> answered.error().orElse(null));
                // jdtls found the method: with no reason, it is not the position that it declines.
                throw reason == null
                        ? LanguageServerException.signatureLeftUnchanged(path, position)
                        : LanguageServerException.signatureNotChangeable(path, position, reason);
            }

            return new ChangeSet(changes);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new JdtlsException("Interrupted while waiting for " + change, interrupted);
        }
    }

    /**
     * The new list as jdtls reads it: a kept parameter as jdtls described it, with its new type if it has one, an added
     * one with no place.
     */
    private static List<JdtlsServer.MethodParameter> newList(
            Path path,
            Position position,
            List<JdtlsServer.MethodParameter> current,
            List<SignatureParameter> parameters) {
        List<JdtlsServer.MethodParameter> list = new ArrayList<>();
        for (SignatureParameter parameter : parameters) {
            switch (parameter) {
                case SignatureParameter.Added added ->
                    list.add(new JdtlsServer.MethodParameter(added.type(), added.name(), added.value(), ADDED));
                case SignatureParameter.Kept kept -> list.add(existing(path, position, current, kept.name()));
                case SignatureParameter.Retyped retyped -> {
                    var kept = existing(path, position, current, retyped.name());
                    list.add(new JdtlsServer.MethodParameter(
                            retyped.type(), kept.name(), kept.defaultValue(), kept.originalIndex()));
                }
            }
        }

        return list;
    }

    private static JdtlsServer.MethodParameter existing(
            Path path, Position position, List<JdtlsServer.MethodParameter> current, String name) {
        return current.stream()
                .filter(candidate -> candidate.name().equals(name))
                .findFirst()
                .orElseThrow(() -> LanguageServerException.noSuchParameter(
                        path,
                        position,
                        name,
                        current.stream().map(JdtlsServer.MethodParameter::name).toList()));
    }
}

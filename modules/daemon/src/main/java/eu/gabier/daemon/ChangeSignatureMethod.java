package eu.gabier.daemon;

import eu.gabier.editing.application.ChangeSignature;
import eu.gabier.editing.domain.Position;
import java.util.Map;
import java.util.Set;

/**
 * {@code change-signature}: gives the method declared at a position of a file a new signature, and the calls of the
 * project follow. The parameters are {@code file} (absolute), {@code line} and {@code column} (from 0, as the protocol
 * counts), {@code returnType} (the new return type; an empty text keeps the one of the method), {@code parameters} (the
 * whole new list in its order, one to a line: the name of a parameter to keep, {@code <type> <name>} to keep it with
 * that type, or {@code <type> <name>=<value>} for one to add; an empty text is a method with no parameter) and {@code
 * dryRun}. The files are edited unless it is a dry run; the result says what changed (or would) and gives the unified
 * diff ({@code ChangedFiles}). A word that is no parameter, the refusals of the language server and of the application
 * of its answer are the problem objects they are.
 */
record ChangeSignatureMethod(ChangeSignature change) implements DaemonMethod {

    private static final String LINE = "line";
    private static final String COLUMN = "column";

    @Override
    public String name() {
        return "change-signature";
    }

    @Override
    public Set<String> parameters() {
        return Set.of(
                ChangeRequest.FILE,
                LINE,
                COLUMN,
                ChangeRequest.RETURN_TYPE,
                ChangeRequest.PARAMETERS,
                ChangeRequest.DRY_RUN);
    }

    @Override
    public Outcome call(Map<String, String> params) {
        var request = new ChangeRequest(name(), params);

        return request.run(change, new Position(request.number(LINE), request.number(COLUMN)));
    }
}

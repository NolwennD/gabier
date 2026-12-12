package eu.gabier.daemon;

import eu.gabier.editing.application.MoveInstanceMethod;
import eu.gabier.editing.domain.Position;
import java.util.Map;
import java.util.Set;

/**
 * {@code move-instance-method}: moves the instance method that encloses a position of a file to the type of one of its parameters or of a field
 * of its class, and the calls of the project follow it. The parameters are {@code file} (absolute), {@code line} and
 * {@code column} (from 0, as the protocol counts), {@code target} (the name of that parameter or field) and {@code
 * dryRun}. The files are edited unless it is a dry run; the result says what changed (or would) and gives the
 * unified diff ({@code ChangedFiles}). The refusals of the language server and of the application of its answer are the
 * problem objects they are.
 */
record MoveInstanceMethodMethod(MoveInstanceMethod move) implements DaemonMethod {

    private static final String LINE = "line";
    private static final String COLUMN = "column";
    private static final String TARGET = "target";

    @Override
    public String name() {
        return "move-instance-method";
    }

    @Override
    public Set<String> parameters() {
        return Set.of(ChangeRequest.FILE, LINE, COLUMN, TARGET, ChangeRequest.DRY_RUN);
    }

    @Override
    public Outcome call(Map<String, String> params) {
        var request = new ChangeRequest(name(), params);

        return request.run(move, new Position(request.number(LINE), request.number(COLUMN)), request.token(TARGET));
    }
}

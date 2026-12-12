package eu.gabier.daemon;

import eu.gabier.editing.application.MoveStaticMember;
import eu.gabier.editing.domain.Position;
import java.util.Map;
import java.util.Set;

/**
 * {@code move-static-member}: moves the static member that encloses a position of a file to another type, and the uses of the project follow
 * it. The parameters are {@code file} (absolute), {@code line} and {@code column} (from 0, as the protocol counts),
 * {@code type} (the qualified name of the type that takes the member) and {@code dryRun}. The files are edited unless it is a dry run; the result says what changed (or would) and gives the
 * unified diff ({@code ChangedFiles}). The refusals of the language server and of the application of its answer are the
 * problem objects they are.
 */
record MoveStaticMemberMethod(MoveStaticMember move) implements DaemonMethod {

    private static final String LINE = "line";
    private static final String COLUMN = "column";
    private static final String TYPE = "type";

    @Override
    public String name() {
        return "move-static-member";
    }

    @Override
    public Set<String> parameters() {
        return Set.of(ChangeRequest.FILE, LINE, COLUMN, TYPE, ChangeRequest.DRY_RUN);
    }

    @Override
    public Outcome call(Map<String, String> params) {
        var request = new ChangeRequest(name(), params);

        return request.run(move, new Position(request.number(LINE), request.number(COLUMN)), request.token(TYPE));
    }
}

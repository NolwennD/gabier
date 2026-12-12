package eu.gabier.editing.application;

import eu.gabier.editing.domain.ChangeApplier;
import eu.gabier.editing.domain.ChangeReport;
import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.FileStore;
import eu.gabier.editing.domain.JavaLanguageServer;
import eu.gabier.editing.domain.Position;
import eu.gabier.shared.error.domain.Assert;
import java.nio.file.Path;

/**
 * Moves an instance method to the type of one of its parameters or of a field of its class: asks the language server
 * what that changes, and applies the answer to the project all or nothing, or only reports it. Whatever refuses,
 * nothing has been written: the server (not ready, file outside the project, a method it does not move, a variable
 * that cannot take it), or the application of the change set.
 */
public final class MoveInstanceMethod {

    private final JavaLanguageServer server;
    private final ChangeApplier applier;

    public MoveInstanceMethod(JavaLanguageServer server, FileStore store) {
        Assert.notNull("server", server);
        Assert.notNull("store", store);

        this.server = server;
        this.applier = new ChangeApplier(store);
    }

    /**
     * Moves the method that encloses the position, and writes the files.
     *
     * @param position inside the method (see {@code Position}: 0-based line and column)
     * @param target the parameter or field whose type takes the method
     * @return what was done
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport apply(Path file, Position position, String target) {
        return applier.apply(changes(file, position, target));
    }

    /**
     * What the move would do, without writing anything.
     *
     * @return the files that would be changed, and the unified diff
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport dryRun(Path file, Position position, String target) {
        return applier.dryRun(changes(file, position, target));
    }

    private ChangeSet changes(Path file, Position position, String target) {
        Assert.notNull("file", file);
        Assert.notNull("position", position);
        Assert.notBlank("target", target);

        return server.moveInstanceMethod(file, position, target);
    }
}

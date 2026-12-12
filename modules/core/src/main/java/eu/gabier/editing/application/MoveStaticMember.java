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
 * Moves a static member to another type: asks the language server what that changes, and applies the answer to the
 * project all or nothing, or only reports it. Whatever refuses, nothing has been written: the server (not ready, file
 * outside the project, a member it does not move), or the application of the change set.
 */
public final class MoveStaticMember {

    private final JavaLanguageServer server;
    private final ChangeApplier applier;

    public MoveStaticMember(JavaLanguageServer server, FileStore store) {
        Assert.notNull("server", server);
        Assert.notNull("store", store);

        this.server = server;
        this.applier = new ChangeApplier(store);
    }

    /**
     * Moves the member that encloses the position, and writes the files.
     *
     * @param position inside the member (see {@code Position}: 0-based line and column)
     * @param type the qualified name of the type that takes the member
     * @return what was done
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport apply(Path file, Position position, String type) {
        return applier.apply(changes(file, position, type));
    }

    /**
     * What the move would do, without writing anything.
     *
     * @return the files that would be changed, and the unified diff
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport dryRun(Path file, Position position, String type) {
        return applier.dryRun(changes(file, position, type));
    }

    private ChangeSet changes(Path file, Position position, String type) {
        Assert.notNull("file", file);
        Assert.notNull("position", position);
        Assert.notBlank("type", type);

        return server.moveStaticMember(file, position, type);
    }
}

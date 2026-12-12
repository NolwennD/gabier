package eu.gabier.editing.application;

import eu.gabier.editing.domain.ChangeApplier;
import eu.gabier.editing.domain.ChangeReport;
import eu.gabier.editing.domain.ChangeSet;
import eu.gabier.editing.domain.FileStore;
import eu.gabier.editing.domain.JavaLanguageServer;
import eu.gabier.editing.domain.Position;
import eu.gabier.editing.domain.SignatureParameter;
import eu.gabier.shared.error.domain.Assert;
import java.nio.file.Path;
import java.util.List;

/**
 * Gives a method a new list of parameters: asks the language server what that changes, and applies the answer to the
 * project all or nothing, or only reports it. Whatever refuses, nothing has been written: the server (not ready, file
 * outside the project, no such parameter, a signature it cannot change), or the application of the change set.
 */
public final class ChangeSignature {

    private final JavaLanguageServer server;
    private final ChangeApplier applier;

    public ChangeSignature(JavaLanguageServer server, FileStore store) {
        Assert.notNull("server", server);
        Assert.notNull("store", store);

        this.server = server;
        this.applier = new ChangeApplier(store);
    }

    /**
     * Gives the method declared at the position the parameters of the list, and writes the files.
     *
     * @param position in the declaration of the method (see {@code Position}: 0-based line and column)
     * @param parameters the whole new list of parameters, in its order
     * @return what was done
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport apply(Path file, Position position, List<SignatureParameter> parameters) {
        return applier.apply(changes(file, position, parameters));
    }

    /**
     * What the change would do, without writing anything.
     *
     * @return the files that would be changed, and the unified diff
     * @throws eu.gabier.editing.domain.LanguageServerException if the server declines
     * @throws eu.gabier.editing.domain.EditingException if the change set of the server cannot be applied
     */
    public ChangeReport dryRun(Path file, Position position, List<SignatureParameter> parameters) {
        return applier.dryRun(changes(file, position, parameters));
    }

    private ChangeSet changes(Path file, Position position, List<SignatureParameter> parameters) {
        Assert.notNull("file", file);
        Assert.notNull("position", position);
        Assert.field("parameters", parameters).notNull().noNullElement();

        return server.changeSignature(file, position, parameters);
    }
}

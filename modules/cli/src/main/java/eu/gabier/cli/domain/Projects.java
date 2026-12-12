package eu.gabier.cli.domain;

import java.nio.file.Path;
import java.util.Optional;

/**
 * The projects a front end that does not run in the folder of one of them can reach: a project is a folder, and each
 * has a daemon of its own. The project of a file is the nearest folder above it that holds a {@code .git} (a folder in a
 * clone, a file in a worktree), else the project the front end was launched in. A folder a caller says it works in is
 * held to more ({@link #projectHolding}): nothing else than the folder says which project its call is about.
 */
public interface Projects {

    /** The folder of the project the front end was launched in. */
    Path launched();

    /** The folder of the project this absolute file belongs to, whether the file exists or not. */
    Path projectOf(Path file);

    /**
     * The project that holds this absolute folder: the nearest one at or above it with a {@code .git}, else the project
     * of the launch when the folder is in it. None when the folder does not exist, is in neither, or is of a project
     * whose daemon cannot be reached apart from that of the launch.
     */
    Optional<Path> projectHolding(Path folder);

    /** The daemon of the project in this folder, as the methods above give it. */
    Daemon daemonOf(Path project);
}

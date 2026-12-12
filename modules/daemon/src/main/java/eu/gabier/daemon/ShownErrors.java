package eu.gabier.daemon;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

/**
 * The last error jdtls showed the user ({@code window/showMessage}, see {@link JdtlsClient}): where it says why it
 * declines a refactoring that it answers with no edit and no message, such as a change of signature. jdtls sends it
 * before the answer, so it is there once the answer is.
 */
final class ShownErrors {

    private final AtomicReference<@Nullable String> last = new AtomicReference<>();

    /** An error jdtls showed. */
    void show(String message) {
        last.set(message);
    }

    /** Forgets what was shown: the next request starts afresh. */
    void clear() {
        last.set(null);
    }

    /** What was shown since the last {@link #clear()}, if anything. */
    Optional<String> last() {
        return Optional.ofNullable(last.get());
    }
}

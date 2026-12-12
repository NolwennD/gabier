package eu.gabier.daemon;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The errors jdtls shows the user ({@code window/showMessage}, see {@link JdtlsClient}): where it says why it declines
 * a refactoring that it answers with no edit and no message, such as a change of signature. jdtls sends it before the
 * answer. The message names no request, so the errors of one are told by when they come: from the moment it is sent to
 * the moment its answer is read.
 */
final class ShownErrors {

    private final AtomicReference<@Nullable String> last = new AtomicReference<>();

    /** An error jdtls showed. */
    void show(String message) {
        last.set(message);
    }

    /**
     * Sends a request and keeps, with its answer, the last error shown while it waited: not one shown before it was
     * sent, and not one shown once it is answered. The requests of one jdtls are sent one at a time.
     *
     * @param request sends the request and returns its answer
     */
    <T> CompletableFuture<Answered<T>> during(Supplier<CompletableFuture<T>> request) {
        last.set(null);

        // thenApply runs where the answer is read, before the messages that follow it are.
        return request.get().thenApply(answer -> new Answered<>(answer, Optional.ofNullable(last.get())));
    }

    /**
     * The answer of a request and what jdtls showed for it.
     *
     * @param answer the answer
     * @param error the last error shown while the request waited, if any
     */
    record Answered<T>(T answer, Optional<String> error) {}
}

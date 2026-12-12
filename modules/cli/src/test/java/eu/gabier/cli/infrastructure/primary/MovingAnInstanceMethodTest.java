package eu.gabier.cli.infrastructure.primary;

import static eu.gabier.cli.infrastructure.primary.CliFixtures.MODIFIED;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class MovingAnInstanceMethodTest extends CliTest {

    private static final String REQUEST = """
        {"jsonrpc":"2.0","id":1,"method":"move-instance-method","params":{"column":"%s","dryRun":"%s","file":"%s",\
        "line":"%s","target":"%s"}}\
        """;

    @Test
    void sendsThePositionCountedFromZeroAndTheDestinationAsItIsTyped() throws IOException {
        try (var daemon = daemonAnswering(MODIFIED.toJson())) {
            assertThat(runWithSocket("move-instance-method", "/project/Shop.java", "6:23", "tag"))
                    .isZero();

            assertThat(daemon.requests())
                    .containsExactly(REQUEST.formatted(22, false, Path.of("/project/Shop.java"), 5, "tag"));
        }
    }

    @Nested
    class ReturningChangedFiles implements ChangesCommandContract {

        @Override
        public CliTest cli() {
            return MovingAnInstanceMethodTest.this;
        }

        @Override
        public String commandName() {
            return "move-instance-method";
        }

        @Override
        public List<String> afterTheFile() {
            return List.of("6:23", "tag");
        }

        @Override
        public String request(boolean dryRun, Path file) {
            return REQUEST.formatted(22, dryRun, file, 5, "tag");
        }
    }
}

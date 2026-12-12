package eu.gabier.cli.infrastructure.primary;

import static eu.gabier.cli.infrastructure.primary.CliFixtures.MODIFIED;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class MovingAStaticMemberTest extends CliTest {

    private static final String REQUEST = """
        {"jsonrpc":"2.0","id":1,"method":"move-static-member","params":{"column":"%s","dryRun":"%s","file":"%s",\
        "line":"%s","type":"%s"}}\
        """;

    @Test
    void sendsThePositionCountedFromZeroAndTheDestinationAsItIsTyped() throws IOException {
        try (var daemon = daemonAnswering(MODIFIED.toJson())) {
            assertThat(runWithSocket("move-static-member", "/project/Shop.java", "6:23", "demo.money.Taxes"))
                    .isZero();

            assertThat(daemon.requests())
                    .containsExactly(
                            REQUEST.formatted(22, false, Path.of("/project/Shop.java"), 5, "demo.money.Taxes"));
        }
    }

    @Nested
    class ReturningChangedFiles implements ChangesCommandContract {

        @Override
        public CliTest cli() {
            return MovingAStaticMemberTest.this;
        }

        @Override
        public String commandName() {
            return "move-static-member";
        }

        @Override
        public List<String> afterTheFile() {
            return List.of("6:23", "demo.money.Taxes");
        }

        @Override
        public String request(boolean dryRun, Path file) {
            return REQUEST.formatted(22, dryRun, file, 5, "demo.money.Taxes");
        }
    }
}

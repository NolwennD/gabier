package eu.gabier.cli.infrastructure.primary;

import static eu.gabier.cli.infrastructure.primary.CliFixtures.MODIFIED;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ChangingASignatureTest extends CliTest {

    private static final String REQUEST = """
        {"jsonrpc":"2.0","id":1,"method":"change-signature","params":{"column":"%s","dryRun":"%s","file":"%s",\
        "line":"%s","parameters":"%s"}}\
        """;

    @Test
    void sendsTheWordsAfterThePositionAsTheNewListOfParametersOneToALine() throws IOException {
        try (var daemon = daemonAnswering(MODIFIED.toJson())) {
            assertThat(runWithSocket(
                            "change-signature",
                            "/project/Pricing.java",
                            "4:9",
                            "unit",
                            "quantity",
                            "java.util.Map<String, Integer> sizes=java.util.Map.of()"))
                    .isZero();

            assertThat(daemon.requests())
                    .containsExactly(REQUEST.formatted(
                            8,
                            false,
                            Path.of("/project/Pricing.java"),
                            3,
                            "unit\\nquantity\\njava.util.Map<String, Integer> sizes=java.util.Map.of()"));
        }
    }

    @Test
    void sendsAnEmptyListWhenNoWordFollowsThePosition() throws IOException {
        try (var daemon = daemonAnswering(MODIFIED.toJson())) {
            assertThat(runWithSocket("change-signature", "/project/Pricing.java", "4:9"))
                    .isZero();

            assertThat(daemon.requests())
                    .containsExactly(REQUEST.formatted(8, false, Path.of("/project/Pricing.java"), 3, ""));
        }
    }

    @Nested
    class ReturningChangedFiles implements ChangesCommandContract {

        @Override
        public CliTest cli() {
            return ChangingASignatureTest.this;
        }

        @Override
        public String commandName() {
            return "change-signature";
        }

        @Override
        public List<String> afterTheFile() {
            return List.of("4:9", "unit");
        }

        @Override
        public String request(boolean dryRun, Path file) {
            return REQUEST.formatted(8, dryRun, file, 3, "unit");
        }
    }
}

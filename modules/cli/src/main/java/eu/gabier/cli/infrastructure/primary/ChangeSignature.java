package eu.gabier.cli.infrastructure.primary;

import eu.gabier.cli.domain.Operations;
import java.util.Map;

/**
 * {@code change-signature [--dry-run] <file> <line>:<column> [<parameter>...]}: the option may stand anywhere after the
 * command. The position is from 1 and goes to the daemon from 0; the words after it are the new list of parameters, one
 * each, and there may be none. It answers as {@code rename} does: the files modified, then the diff.
 */
final class ChangeSignature implements Capability {

    static final Command COMMAND = Command.called("change-signature")
            .usage("gabier [--json] change-signature [--dry-run] <file> <line>:<column> [<parameter>...]")
            .example("""
                $ gabier change-signature --dry-run src/main/java/demo/Pricing.java 4:9 unit quantity "int discount=0"
                dry run, nothing written
                modified /work/demo/src/main/java/demo/Pricing.java
                modified /work/demo/src/main/java/demo/Checkout.java
                ...\
                """)
            .asksTheDaemon(Operations.CHANGE_SIGNATURE);

    @Override
    public Command command() {
        return COMMAND;
    }

    @Override
    public void run(Invocation invocation) {
        var arguments = invocation.arguments();
        var operands = arguments.atLeast(2);
        var position = operands.position(1);
        var words = operands.operands();
        ChangedFilesReply.ask(
                        invocation,
                        Operations.CHANGE_SIGNATURE,
                        Map.of(
                                "file", operands.file(0).toString(),
                                "line", position.line(),
                                "column", position.column(),
                                "parameters", words.subList(2, words.size()),
                                "dryRun", arguments.dryRun()))
                .print();
    }
}

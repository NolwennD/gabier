package eu.gabier.cli.infrastructure.primary;

import eu.gabier.cli.domain.Operations;
import java.util.Map;

/**
 * {@code move-static-member [--dry-run] <file> <line>:<column> <type>}: the option may stand anywhere after the command. The position is
 * from 1 and goes to the daemon from 0; the last word is the type that takes the member. It answers as {@code rename} does: the files modified,
 * then the diff.
 */
final class MoveStaticMember implements Capability {

    static final Command COMMAND = Command.called("move-static-member")
            .usage("gabier [--json] move-static-member [--dry-run] <file> <line>:<column> <type>")
            .example("""
                $ gabier move-static-member --dry-run src/main/java/demo/Shop.java 6:23 demo.money.Taxes
                dry run, nothing written
                modified /work/demo/src/main/java/demo/Shop.java
                modified /work/demo/src/main/java/demo/money/Taxes.java
                modified /work/demo/src/main/java/demo/app/Till.java
                ...\
                """)
            .asksTheDaemon(Operations.MOVE_STATIC_MEMBER);

    @Override
    public Command command() {
        return COMMAND;
    }

    @Override
    public void run(Invocation invocation) {
        var arguments = invocation.arguments();
        var operands = arguments.operands(3);
        var position = operands.position(1);
        ChangedFilesReply.ask(
                        invocation,
                        Operations.MOVE_STATIC_MEMBER,
                        Map.of(
                                "file", operands.file(0).toString(),
                                "line", position.line(),
                                "column", position.column(),
                                "type", operands.operand(2),
                                "dryRun", arguments.dryRun()))
                .print();
    }
}

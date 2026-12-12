package eu.gabier.cli.infrastructure.primary;

import eu.gabier.cli.domain.Operations;
import java.util.Map;

/**
 * {@code move-instance-method [--dry-run] <file> <line>:<column> <target>}: the option may stand anywhere after the command. The position is
 * from 1 and goes to the daemon from 0; the last word is the variable whose type takes the method. It answers as {@code rename} does: the files modified,
 * then the diff.
 */
final class MoveInstanceMethod implements Capability {

    static final Command COMMAND = Command.called("move-instance-method")
            .usage("gabier [--json] move-instance-method [--dry-run] <file> <line>:<column> <target>")
            .example("""
                $ gabier move-instance-method --dry-run src/main/java/demo/Shop.java 10:16 tag
                dry run, nothing written
                modified /work/demo/src/main/java/demo/Shop.java
                modified /work/demo/src/main/java/demo/Tag.java
                modified /work/demo/src/main/java/demo/app/Till.java
                ...\
                """)
            .asksTheDaemon(Operations.MOVE_INSTANCE_METHOD);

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
                        Operations.MOVE_INSTANCE_METHOD,
                        Map.of(
                                "file", operands.file(0).toString(),
                                "line", position.line(),
                                "column", position.column(),
                                "target", operands.operand(2),
                                "dryRun", arguments.dryRun()))
                .print();
    }
}

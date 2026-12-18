package eu.gabier.cli.infrastructure.primary;

import eu.gabier.cli.domain.Operations;
import java.util.Map;

/**
 * {@code change-signature [--dry-run] [--return-type=<type>] <file> <line>:<column> [<parameter>...]}: the options may
 * stand anywhere after the command. The position is from 1 and goes to the daemon from 0; the words after it are the
 * new list of parameters, one each, and there may be none. With no {@code --return-type}, the return type sent is empty,
 * which keeps the one of the method. It answers as {@code rename} does: the files modified, then the diff.
 */
final class ChangeSignature implements Capability {

    static final Command COMMAND = Command.called("change-signature")
            .usage("gabier [--json] change-signature [--dry-run] [--return-type=<type>] <file> <line>:<column>"
                    + " [<parameter>...]")
            .example("""
                $ gabier change-signature --dry-run src/main/java/demo/Pricing.java 4:9 unit quantity "int discount=0"
                dry run, nothing written
                modified /work/demo/src/main/java/demo/Pricing.java
                modified /work/demo/src/main/java/demo/Checkout.java
                ...
                $ gabier change-signature --dry-run --return-type=long src/main/java/demo/Pricing.java 4:9 unit \
                "long quantity"
                dry run, nothing written
                modified /work/demo/src/main/java/demo/Pricing.java
                ...\
                """)
            .asksTheDaemon(Operations.CHANGE_SIGNATURE)
            .withNotes("""
                --return-type=<type> is the new return type, in one word of the command line (quote it when it has\
                 spaces); without it, the method keeps its own. A parameter is one word too: "long quantity".\
                """);

    private static final String RETURN_TYPE = "--return-type=";

    @Override
    public Command command() {
        return COMMAND;
    }

    @Override
    public void run(Invocation invocation) {
        var arguments = invocation.arguments();
        var returnType = arguments.valueOf(RETURN_TYPE);
        if (returnType.filter(String::isBlank).isPresent()) {
            throw UsageException.unsupportedArguments(arguments.all());
        }
        var operands = arguments.withoutOptions(RETURN_TYPE).atLeast(2);
        var position = operands.position(1);
        var words = operands.operands();
        ChangedFilesReply.ask(
                        invocation,
                        Operations.CHANGE_SIGNATURE,
                        Map.of(
                                "file", operands.file(0).toString(),
                                "line", position.line(),
                                "column", position.column(),
                                "returnType", returnType.orElse(""),
                                "parameters", words.subList(2, words.size()),
                                "dryRun", arguments.dryRun()))
                .print();
    }
}

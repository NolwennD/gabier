package eu.gabier.editing.domain;

import eu.gabier.shared.error.domain.Assert;
import java.util.List;
import java.util.Optional;

/**
 * What the signature of a method becomes: the whole list of its parameters, and its return type when that changes. The
 * words of the language are not checked here: the language server refuses a type that Java does not take.
 *
 * @param returnType the new return type, as written in the declaration; none keeps the one the method has
 * @param parameters the whole new list of parameters, in its order
 */
public record NewSignature(Optional<String> returnType, List<SignatureParameter> parameters) {

    public NewSignature {
        Assert.notNull("returnType", returnType);
        returnType.ifPresent(type -> Assert.notBlank("returnType", type));
        Assert.field("parameters", parameters).notNull().noNullElement();
        parameters = List.copyOf(parameters);
    }

    /** A new list of parameters for a method that keeps its return type. */
    public NewSignature(List<SignatureParameter> parameters) {
        this(Optional.empty(), parameters);
    }

    /** A new return type, with the list of parameters the method gets along with it. */
    public NewSignature(String returnType, List<SignatureParameter> parameters) {
        this(Optional.of(returnType), parameters);
    }
}

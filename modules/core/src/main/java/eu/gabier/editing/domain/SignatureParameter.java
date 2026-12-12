package eu.gabier.editing.domain;

import eu.gabier.shared.error.domain.Assert;

/**
 * One parameter of the new signature of a method, in the list that says what the signature becomes: a parameter the
 * method has, which is kept, or one to add. A parameter the method has and the list does not name is removed. The words
 * of the language are not checked here: the language server refuses a type, a name or a value that Java does not take.
 */
public sealed interface SignatureParameter {

    /**
     * A parameter the method has, kept at the place the list puts it.
     *
     * @param name its name
     */
    record Kept(String name) implements SignatureParameter {

        public Kept {
            Assert.notBlank("name", name);
        }
    }

    /**
     * A parameter to add.
     *
     * @param type its type, as written in the declaration
     * @param name its name
     * @param value what every call gets for it, as written in Java
     */
    record Added(String type, String name, String value) implements SignatureParameter {

        public Added {
            Assert.notBlank("type", type);
            Assert.notBlank("name", name);
            Assert.notBlank("value", value);
        }
    }

    /**
     * The parameter a text spells: {@code name} for one that is kept, {@code <type> <name>=<value>} for one to add. The
     * value starts after the first equal sign, and the name is the last word before it.
     *
     * @throws EditingException if the text has neither form
     */
    static SignatureParameter of(String text) {
        Assert.notNull("text", text);

        int equals = text.indexOf('=');
        String declaration = (equals < 0 ? text : text.substring(0, equals)).strip();
        int space = declaration.length() - 1;
        while (space >= 0 && !Character.isWhitespace(declaration.charAt(space))) {
            space--;
        }
        if (equals < 0) {
            if (declaration.isEmpty() || space >= 0) {
                throw EditingException.notAParameter(text);
            }

            return new Kept(declaration);
        }
        String value = text.substring(equals + 1).strip();
        if (space < 0 || value.isEmpty()) {
            throw EditingException.notAParameter(text);
        }

        return new Added(declaration.substring(0, space).strip(), declaration.substring(space + 1), value);
    }
}

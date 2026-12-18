package eu.gabier.editing.domain;

import eu.gabier.shared.error.domain.Assert;

/**
 * One parameter of the new signature of a method, in the list that says what the signature becomes: a parameter the
 * method has, which is kept, as it is or with another type, or one to add. A parameter the method has and the list does
 * not name is removed. The words of the language are not checked here: the language server refuses a type, a name or a
 * value that Java does not take.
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
     * A parameter the method has, kept at the place the list puts it, with another type.
     *
     * @param type its new type, as written in the declaration
     * @param name its name, which does not change
     */
    record Retyped(String type, String name) implements SignatureParameter {

        public Retyped {
            Assert.notBlank("type", type);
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
     * The parameter a text spells: {@code name} for one that is kept, {@code <type> <name>} for one that is kept with
     * another type, {@code <type> <name>=<value>} for one to add. The value starts after the first equal sign that is
     * not between the parentheses of an annotation, and the name is the last word before it, or the last word of a text
     * with no value.
     *
     * @throws EditingException if the text has none of these forms
     */
    static SignatureParameter of(String text) {
        Assert.notNull("text", text);

        int equals = valueSign(text);
        String declaration = (equals < 0 ? text : text.substring(0, equals)).strip();
        int space = declaration.length() - 1;
        while (space >= 0 && !Character.isWhitespace(declaration.charAt(space))) {
            space--;
        }
        if (equals < 0) {
            if (declaration.isEmpty()) {
                throw EditingException.notAParameter(text);
            }

            return space < 0
                    ? new Kept(declaration)
                    : new Retyped(declaration.substring(0, space).strip(), declaration.substring(space + 1));
        }
        String value = text.substring(equals + 1).strip();
        if (space < 0 || value.isEmpty()) {
            throw EditingException.notAParameter(text);
        }

        return new Added(declaration.substring(0, space).strip(), declaration.substring(space + 1), value);
    }

    /**
     * The place of the equal sign that the value follows: the first one outside the parentheses of the annotations of the
     * type, -1 if there is none. A string or a character between those parentheses is read as a whole.
     */
    private static int valueSign(String text) {
        int depth = 0;
        char quote = 0;
        int at = 0;
        while (at < text.length()) {
            char read = text.charAt(at);
            if (quote != 0) {
                if (read == '\\') {
                    at++;
                } else if (read == quote) {
                    quote = 0;
                }
            } else if (read == '=' && depth == 0) {
                return at;
            } else if (read == '(') {
                depth++;
            } else if (read == ')') {
                depth--;
            } else if (depth > 0 && (read == '"' || read == '\'')) {
                quote = read;
            }
            at++;
        }

        return -1;
    }
}

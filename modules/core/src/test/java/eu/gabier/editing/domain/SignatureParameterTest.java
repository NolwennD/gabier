package eu.gabier.editing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import eu.gabier.shared.error.domain.ErrorStatus;
import eu.gabier.shared.error.domain.MissingMandatoryValueException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SignatureParameterTest {

    @Test
    void aNameAloneIsAParameterThatIsKept() {
        assertThat(SignatureParameter.of("quantity")).isEqualTo(new SignatureParameter.Kept("quantity"));
    }

    @Test
    void aTypeANameAndAValueAreAParameterThatIsAdded() {
        assertThat(SignatureParameter.of("int discount=0"))
                .isEqualTo(new SignatureParameter.Added("int", "discount", "0"));
    }

    @Test
    void theTypeMayHoldSpacesAndTheValueSpacesAndEqualSigns() {
        assertThat(SignatureParameter.of("java.util.Map<String, int[]> sizes=java.util.Map.of(\"a = b\", new int[0])"))
                .isEqualTo(new SignatureParameter.Added(
                        "java.util.Map<String, int[]>", "sizes", "java.util.Map.of(\"a = b\", new int[0])"));
        assertThat(SignatureParameter.of("boolean same=1 == 1"))
                .isEqualTo(new SignatureParameter.Added("boolean", "same", "1 == 1"));
        assertThat(SignatureParameter.of("  String...   names = \"x\" "))
                .isEqualTo(new SignatureParameter.Added("String...", "names", "\"x\""));
    }

    @Test
    void theValueStartsAfterTheFirstEqualSignThatIsNotInAnAnnotation() {
        assertThat(SignatureParameter.of("@Size(max=3) String s=\"\""))
                .isEqualTo(new SignatureParameter.Added("@Size(max=3) String", "s", "\"\""));
        assertThat(SignatureParameter.of("String @Size(min = 1, max = 3) [] names=new String[0]"))
                .isEqualTo(new SignatureParameter.Added("String @Size(min = 1, max = 3) []", "names", "new String[0]"));
        assertThat(SignatureParameter.of("@Each(of=@Size(max=3)) String s=null"))
                .isEqualTo(new SignatureParameter.Added("@Each(of=@Size(max=3)) String", "s", "null"));
    }

    @Test
    void aParenthesisOrAnEqualSignInALiteralOfAnAnnotationIsNotReadAsOne() {
        assertThat(SignatureParameter.of("@Match(\"\\\")=\") String s=null"))
                .isEqualTo(new SignatureParameter.Added("@Match(\"\\\")=\") String", "s", "null"));
        assertThat(SignatureParameter.of("@Split(by=')', or='\\'') String s=\"=\""))
                .isEqualTo(new SignatureParameter.Added("@Split(by=')', or='\\'') String", "s", "\"=\""));
    }

    @Test
    void aTypeAndANameWithNoValueAreAKeptParameterThatGetsThatType() {
        assertThat(SignatureParameter.of("long cents")).isEqualTo(new SignatureParameter.Retyped("long", "cents"));
        assertThat(SignatureParameter.of("  java.util.Map<String, Integer>   sizes "))
                .isEqualTo(new SignatureParameter.Retyped("java.util.Map<String, Integer>", "sizes"));
        assertThat(SignatureParameter.of("@Size(max=3) String s"))
                .isEqualTo(new SignatureParameter.Retyped("@Size(max=3) String", "s"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "limit=1", "int limit=", "int limit= ", "=1", " = "})
    void refusesAWordThatIsNeither(String text) {
        assertThatExceptionOfType(EditingException.class)
                .isThrownBy(() -> SignatureParameter.of(text))
                .satisfies(refused -> {
                    assertThat(refused.key()).isEqualTo(EditingErrorKey.NOT_A_PARAMETER);
                    assertThat(refused.status()).isEqualTo(ErrorStatus.BAD_REQUEST);
                    assertThat(refused.parameters()).isEqualTo(Map.of("parameter", text));
                    assertThat(refused.getMessage())
                            .isEqualTo("\"" + text + "\" is not a parameter: write the name of a parameter to keep,"
                                    + " \"<type> <name>\" to give it another type, or \"<type> <name>=<value>\" for a"
                                    + " parameter to add, the value being what the calls get");
                });
    }

    @Test
    void rejectsMissingValues() {
        assertThatExceptionOfType(MissingMandatoryValueException.class).isThrownBy(() -> SignatureParameter.of(null));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Kept(" "));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Retyped(" ", "name"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Retyped("int", " "));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Added(" ", "name", "1"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Added("int", " ", "1"));
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new SignatureParameter.Added("int", "name", " "));
    }
}

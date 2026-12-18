package eu.gabier.editing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import eu.gabier.shared.error.domain.MissingMandatoryValueException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NewSignatureTest {

    private static final SignatureParameter UNIT = new SignatureParameter.Kept("unit");

    @Test
    void keepsTheReturnTypeWhenItNamesNone() {
        assertThat(new NewSignature(List.of(UNIT)).returnType()).isEmpty();
    }

    @Test
    void holdsTheReturnTypeAndACopyOfTheList() {
        List<SignatureParameter> list = new ArrayList<>(List.of(UNIT));

        var signature = new NewSignature("long", list);
        list.clear();

        assertThat(signature.returnType()).contains("long");
        assertThat(signature.parameters()).containsExactly(UNIT);
    }

    @Test
    void rejectsMissingValues() {
        assertThatExceptionOfType(MissingMandatoryValueException.class)
                .isThrownBy(() -> new NewSignature(" ", List.of()));
        assertThatExceptionOfType(MissingMandatoryValueException.class).isThrownBy(() -> new NewSignature(null));
    }
}

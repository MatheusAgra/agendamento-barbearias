package com.barberplatform;

import com.barberplatform.identity.BrazilianDocumentValidator;
import com.barberplatform.shared.api.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BrazilianDocumentValidatorTest {

    @Test
    void acceptsValidFormattedOrRawCpfAndCnpj() {
        assertThat(BrazilianDocumentValidator.normalizeAndValidate("529.982.247-25"))
                .isEqualTo("52998224725");
        assertThat(BrazilianDocumentValidator.normalizeAndValidate("52998224725"))
                .isEqualTo("52998224725");
        assertThat(BrazilianDocumentValidator.normalizeAndValidate("11.222.333/0001-81"))
                .isEqualTo("11222333000181");
        assertThat(BrazilianDocumentValidator.normalizeAndValidate("11222333000181"))
                .isEqualTo("11222333000181");
    }

    @Test
    void rejectsInvalidCheckDigitsRepeatedDigitsAndBadFormats() {
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("11111111111"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("00000000000000"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("52998224726"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("11222333000182"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("5299822472"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate("5299822472a"));
        assertThrows(ApiException.class, () -> BrazilianDocumentValidator.normalizeAndValidate(" "));
    }
}

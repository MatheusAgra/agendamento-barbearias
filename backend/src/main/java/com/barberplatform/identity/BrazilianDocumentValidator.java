package com.barberplatform.identity;

import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;

import java.util.regex.Pattern;

public final class BrazilianDocumentValidator {

    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("^[0-9.\\-/\\s]+$");
    private static final int[] CNPJ_FIRST_WEIGHTS = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] CNPJ_SECOND_WEIGHTS = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private BrazilianDocumentValidator() {
    }

    public static String normalizeAndValidate(String rawDocument) {
        if (rawDocument == null || rawDocument.isBlank() || !ALLOWED_CHARACTERS.matcher(rawDocument).matches()) {
            throw invalidDocument();
        }
        String digits = rawDocument.replaceAll("[^0-9]", "");
        if (digits.length() == 11 && isValidCpf(digits)) {
            return digits;
        }
        if (digits.length() == 14 && isValidCnpj(digits)) {
            return digits;
        }
        throw invalidDocument();
    }

    private static boolean isValidCpf(String digits) {
        if (hasAllEqualDigits(digits)) {
            return false;
        }
        int firstCheck = cpfCheckDigit(digits, 9, 10);
        int secondCheck = cpfCheckDigit(digits, 10, 11);
        return digitAt(digits, 9) == firstCheck && digitAt(digits, 10) == secondCheck;
    }

    private static int cpfCheckDigit(String digits, int length, int startWeight) {
        int sum = 0;
        for (int index = 0; index < length; index++) {
            sum += digitAt(digits, index) * (startWeight - index);
        }
        int remainder = (sum * 10) % 11;
        return remainder == 10 ? 0 : remainder;
    }

    private static boolean isValidCnpj(String digits) {
        if (hasAllEqualDigits(digits)) {
            return false;
        }
        int firstCheck = cnpjCheckDigit(digits, CNPJ_FIRST_WEIGHTS);
        int secondCheck = cnpjCheckDigit(digits, CNPJ_SECOND_WEIGHTS);
        return digitAt(digits, 12) == firstCheck && digitAt(digits, 13) == secondCheck;
    }

    private static int cnpjCheckDigit(String digits, int[] weights) {
        int sum = 0;
        for (int index = 0; index < weights.length; index++) {
            sum += digitAt(digits, index) * weights[index];
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private static boolean hasAllEqualDigits(String digits) {
        char first = digits.charAt(0);
        for (int index = 1; index < digits.length(); index++) {
            if (digits.charAt(index) != first) {
                return false;
            }
        }
        return true;
    }

    private static int digitAt(String digits, int index) {
        return digits.charAt(index) - '0';
    }

    private static ApiException invalidDocument() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT", "Informe um CPF ou CNPJ válido.");
    }
}

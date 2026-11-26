package com.barberplatform.identity;

import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

final class AccountPasswordRules {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTE_LENGTH = 32;

    private AccountPasswordRules() {
    }

    static String normalizeName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Informe o nome completo.");
        }
        String trimmed = rawName.trim();
        if (trimmed.length() > 160) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "O nome deve ter no máximo 160 caracteres.");
        }
        return trimmed;
    }

    static String normalizeEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Informe um e-mail válido.");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 320 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Informe um e-mail válido.");
        }
        return normalized;
    }

    static void validateNewPassword(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PASSWORD",
                    "A senha deve ter pelo menos 8 caracteres e no máximo 72 bytes UTF-8."
            );
        }
        int codePoints = rawPassword.codePointCount(0, rawPassword.length());
        int utf8Bytes = rawPassword.getBytes(StandardCharsets.UTF_8).length;
        if (codePoints < 8 || utf8Bytes > 72) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PASSWORD",
                    "A senha deve ter pelo menos 8 caracteres e no máximo 72 bytes UTF-8."
            );
        }
    }

    static boolean isWithinBcryptLimit(String rawPassword) {
        return rawPassword != null
                && !rawPassword.isBlank()
                && rawPassword.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    static String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm is not available", exception);
        }
    }
}

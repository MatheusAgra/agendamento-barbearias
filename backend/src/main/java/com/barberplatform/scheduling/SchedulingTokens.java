package com.barberplatform.scheduling;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Utilitário interno para geração de tokens de gerenciamento, códigos curtos e resumos SHA-256.
 */
final class SchedulingTokens {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final String BOOKING_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int BOOKING_CODE_LENGTH = 6;

    private SchedulingTokens() {
    }

    static String generateManagementToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String generateBookingCode() {
        StringBuilder code = new StringBuilder("AG-");
        for (int index = 0; index < BOOKING_CODE_LENGTH; index++) {
            int randomIndex = SECURE_RANDOM.nextInt(BOOKING_CODE_ALPHABET.length());
            code.append(BOOKING_CODE_ALPHABET.charAt(randomIndex));
        }
        return code.toString();
    }

    static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível", exception);
        }
    }
}

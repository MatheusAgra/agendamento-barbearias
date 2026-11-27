package com.barberplatform.identity;

import com.barberplatform.shared.api.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class OwnerRegistrationService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public OwnerRegistrationService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public SessionController.SessionUser registerOwner(
            String rawName,
            String rawEmail,
            String rawPassword,
            String rawDocumentNumber
    ) {
        String normalizedName = normalizeName(rawName);
        String normalizedEmail = normalizeEmail(rawEmail);
        validatePassword(rawPassword);
        String normalizedDocument = BrazilianDocumentValidator.normalizeAndValidate(rawDocumentNumber);

        UUID id = UUID.randomUUID();
        String passwordHash = passwordEncoder.encode(rawPassword);

        try {
            jdbcTemplate.update("""
                            INSERT INTO users (id, email, display_name, password_hash, role, enabled, document_number)
                            VALUES (?, ?, ?, ?, ?, TRUE, ?)
                            """,
                    id,
                    normalizedEmail,
                    normalizedName,
                    passwordHash,
                    AccountRole.BARBERSHOP_OWNER.name(),
                    normalizedDocument
            );
        } catch (DuplicateKeyException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Já existe uma conta cadastrada com este e-mail."
            );
        }

        return new SessionController.SessionUser(id, normalizedName, normalizedEmail, AccountRole.BARBERSHOP_OWNER);
    }

    private static String normalizeName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Informe seu nome completo.");
        }
        String trimmed = rawName.trim();
        if (trimmed.length() > 160) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "O nome deve ter no máximo 160 caracteres.");
        }
        return trimmed;
    }

    private static String normalizeEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Informe um e-mail válido.");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 320 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Informe um e-mail válido.");
        }
        return normalized;
    }

    private static void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PASSWORD",
                    "A senha deve ter entre 12 e 72 bytes UTF-8."
            );
        }
        int codePoints = rawPassword.codePointCount(0, rawPassword.length());
        int utf8Bytes = rawPassword.getBytes(StandardCharsets.UTF_8).length;
        if (codePoints < 12 || utf8Bytes > 72) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PASSWORD",
                    "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8."
            );
        }
    }
}

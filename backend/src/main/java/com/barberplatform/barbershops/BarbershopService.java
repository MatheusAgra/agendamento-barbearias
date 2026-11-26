package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopResponse;
import com.barberplatform.barbershops.api.BarbershopUpsertRequest;
import com.barberplatform.billing.BillingRepository;
import com.barberplatform.billing.BillingService;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.shared.api.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class BarbershopService {

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern PHONE_ALLOWED_CHARACTERS = Pattern.compile("^[0-9()+\\-\\s]+$");

    private static final Set<String> RESERVED_SLUGS = Set.of(
            "platform", "login", "register", "onboarding", "barbershop", "barbershops",
            "api", "webhooks", "b", "admin", "auth", "billing", "session", "assets", "static"
    );

    private static final Set<String> BRAZILIAN_STATES = Set.of(
            "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG",
            "PA", "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO"
    );

    private final BarbershopRepository barbershopRepository;
    private final BillingRepository billingRepository;
    private final BillingService billingService;

    public BarbershopService(
            BarbershopRepository barbershopRepository,
            BillingRepository billingRepository,
            BillingService billingService
    ) {
        this.barbershopRepository = barbershopRepository;
        this.billingRepository = billingRepository;
        this.billingService = billingService;
    }

    @Transactional
    public BarbershopResponse create(UUID ownerUserId, BarbershopUpsertRequest request) {
        billingRepository.lockOwnerAccount(ownerUserId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Conta não encontrada."));

        if (barbershopRepository.findByOwnerUserId(ownerUserId).isPresent()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BARBERSHOP_ALREADY_EXISTS",
                    "Esta conta já possui uma barbearia cadastrada."
            );
        }

        BillingStatusResponse billingStatus = billingService.status(ownerUserId);
        if (!billingStatus.canCreateBarbershop()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_PAYMENT_REQUIRED",
                    "É necessário confirmar o pagamento da assinatura antes de cadastrar a barbearia."
            );
        }

        ValidatedBarbershopData data = validate(request);
        if (barbershopRepository.existsBySlugIgnoreCaseExcludingId(data.slug(), null)) {
            throw duplicateSlugException();
        }

        UUID barbershopId = UUID.randomUUID();
        try {
            barbershopRepository.insertBarbershop(
                    barbershopId,
                    ownerUserId,
                    data.name(),
                    data.city(),
                    data.state(),
                    data.phone(),
                    data.slug()
            );
        } catch (DuplicateKeyException exception) {
            throw mapDuplicateKey(exception);
        }

        barbershopRepository.linkBillingRecordsToBarbershop(ownerUserId, barbershopId);

        return new BarbershopResponse(
                barbershopId.toString(),
                data.name(),
                data.city(),
                data.state(),
                data.phone(),
                data.slug(),
                "active"
        );
    }

    @Transactional(readOnly = true)
    public BarbershopResponse getMine(UUID ownerUserId) {
        return barbershopRepository.findByOwnerUserId(ownerUserId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));
    }

    @Transactional
    public BarbershopResponse updateMine(UUID ownerUserId, BarbershopUpsertRequest request) {
        BarbershopResponse existing = barbershopRepository.findByOwnerUserId(ownerUserId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));

        if ("suspended".equals(existing.status())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "BARBERSHOP_SUSPENDED",
                    "Sua barbearia está suspensa pela plataforma. Entre em contato com o suporte para reativação."
            );
        }

        BillingStatusResponse billingStatus = billingService.status(ownerUserId);
        if (!billingStatus.accessState().isOperationallyAllowed()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_BLOCKED",
                    "Sua assinatura está bloqueada ou expirada. Regularize a cobrança para editar a barbearia."
            );
        }

        ValidatedBarbershopData data = validate(request);
        UUID barbershopId = UUID.fromString(existing.id());
        if (barbershopRepository.existsBySlugIgnoreCaseExcludingId(data.slug(), barbershopId)) {
            throw duplicateSlugException();
        }

        try {
            barbershopRepository.updateBarbershop(
                    barbershopId,
                    ownerUserId,
                    data.name(),
                    data.city(),
                    data.state(),
                    data.phone(),
                    data.slug()
            );
        } catch (DuplicateKeyException exception) {
            throw mapDuplicateKey(exception);
        }

        return new BarbershopResponse(
                existing.id(),
                data.name(),
                data.city(),
                data.state(),
                data.phone(),
                data.slug(),
                existing.status()
        );
    }

    private static ValidatedBarbershopData validate(BarbershopUpsertRequest request) {
        String name = normalizeText(request.name(), 2, 160, "INVALID_NAME",
                "O nome da barbearia deve ter entre 2 e 160 caracteres.");
        String city = normalizeText(request.city(), 2, 100, "INVALID_CITY",
                "A cidade deve ter entre 2 e 100 caracteres.");
        String state = normalizeState(request.state());
        String phone = normalizePhone(request.phone());
        String slug = validateSlug(request.slug());
        return new ValidatedBarbershopData(name, city, state, phone, slug);
    }

    private static String normalizeText(String raw, int min, int max, String code, String message) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        String trimmed = raw.trim();
        if (trimmed.length() < min || trimmed.length() > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        return trimmed;
    }

    private static String normalizeState(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATE", "Informe uma UF brasileira válida.");
        }
        String normalized = rawState.trim().toUpperCase(Locale.ROOT);
        if (!BRAZILIAN_STATES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATE", "Informe uma UF brasileira válida.");
        }
        return normalized;
    }

    private static String normalizePhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank() || !PHONE_ALLOWED_CHARACTERS.matcher(rawPhone).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PHONE",
                    "Informe um telefone ou WhatsApp válido."
            );
        }
        String trimmed = rawPhone.trim();
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (trimmed.length() > 32 || digits.length() < 10 || digits.length() > 15) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PHONE",
                    "Informe um telefone ou WhatsApp válido com DDD (10 a 15 dígitos)."
            );
        }
        return trimmed;
    }

    private static String validateSlug(String rawSlug) {
        if (rawSlug == null || rawSlug.isBlank()) {
            throw invalidSlugException();
        }
        String trimmed = rawSlug.trim();
        if (trimmed.length() < 2 || trimmed.length() > 100 || !SLUG_PATTERN.matcher(trimmed).matches()) {
            throw invalidSlugException();
        }
        if (RESERVED_SLUGS.contains(trimmed)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "RESERVED_SLUG",
                    "Este endereço público é reservado pelo sistema. Escolha outro identificador em letras minúsculas, números e hífens."
            );
        }
        return trimmed;
    }

    private static ApiException invalidSlugException() {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "INVALID_SLUG",
                "O endereço público (slug) deve ter de 2 a 100 caracteres usando apenas letras minúsculas, números e hífens (ex.: barbearia-centro)."
        );
    }

    private static ApiException duplicateSlugException() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "SLUG_ALREADY_TAKEN",
                "Este endereço público já está em uso por outra barbearia."
        );
    }

    private static ApiException mapDuplicateKey(DuplicateKeyException exception) {
        String message = exception.getMessage() == null ? "" : exception.getMessage();
        if (message.contains("barbershops_owner_user_unique")) {
            return new ApiException(
                    HttpStatus.CONFLICT,
                    "BARBERSHOP_ALREADY_EXISTS",
                    "Esta conta já possui uma barbearia cadastrada."
            );
        }
        return duplicateSlugException();
    }

    private record ValidatedBarbershopData(String name, String city, String state, String phone, String slug) {
    }
}

package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopResponse;
import com.barberplatform.barbershops.api.BarbershopUpsertRequest;
import com.barberplatform.billing.BillingRepository;
import com.barberplatform.billing.BillingService;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.shared.api.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class BarbershopService {

    public static final String DEFAULT_ACCENT_COLOR = "cobalt";
    public static final int DEFAULT_SLOT_INTERVAL_MINUTES = 15;
    public static final int DEFAULT_MIN_BOOKING_NOTICE_MINUTES = 30;
    public static final int DEFAULT_MAX_BOOKING_ADVANCE_DAYS = 30;
    public static final int DEFAULT_CANCELLATION_DEADLINE_HOURS = 2;
    public static final boolean DEFAULT_REMINDER_ENABLED = true;
    public static final int DEFAULT_REMINDER_HOURS_BEFORE = 2;

    private static final Set<Integer> ALLOWED_SLOT_INTERVALS = Set.of(15, 20, 30, 60);
    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern PHONE_ALLOWED_CHARACTERS = Pattern.compile("^[0-9()+\\-\\s]+$");
    private static final Pattern INSTAGRAM_URL_PATTERN = Pattern.compile(
            "^(?:https?://)?(?:www\\.)?instagram\\.com/([^/?#]+)/?(?:[?#].*)?$",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern INSTAGRAM_HANDLE_PATTERN = Pattern.compile("^[a-zA-Z0-9._]{1,30}$");

    private static final Set<String> ALLOWED_ACCENT_COLORS = Set.of(
            "cobalt", "emerald", "amber", "copper", "crimson", "violet"
    );

    private static final Set<String> RESERVED_SLUGS = Set.of(
            "platform", "login", "register", "onboarding", "barbershop", "barbershops",
            "api", "webhooks", "b", "admin", "auth", "billing", "session", "assets",
            "static", "privacy", "terms", "forgot-password", "set-password"
    );

    private static final Set<String> BRAZILIAN_STATES = Set.of(
            "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG",
            "PA", "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO"
    );

    private final BarbershopRepository barbershopRepository;
    private final BillingRepository billingRepository;
    private final BillingService billingService;
    private final BarbershopAccessResolver accessResolver;

    public BarbershopService(
            BarbershopRepository barbershopRepository,
            BillingRepository billingRepository,
            BillingService billingService,
            BarbershopAccessResolver accessResolver
    ) {
        this.barbershopRepository = barbershopRepository;
        this.billingRepository = billingRepository;
        this.billingService = billingService;
        this.accessResolver = accessResolver;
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

        ValidatedBarbershopData data = validate(
                request,
                DEFAULT_ACCENT_COLOR,
                DEFAULT_SLOT_INTERVAL_MINUTES,
                DEFAULT_MIN_BOOKING_NOTICE_MINUTES,
                DEFAULT_MAX_BOOKING_ADVANCE_DAYS,
                DEFAULT_CANCELLATION_DEADLINE_HOURS,
                DEFAULT_REMINDER_ENABLED,
                DEFAULT_REMINDER_HOURS_BEFORE
        );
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
                    data.slug(),
                    data.description(),
                    data.addressLine(),
                    data.neighborhood(),
                    data.instagramHandle(),
                    data.accentColor(),
                    data.bookingSlotIntervalMinutes(),
                    data.minBookingNoticeMinutes(),
                    data.maxBookingAdvanceDays(),
                    data.cancellationDeadlineHours(),
                    data.reminderEnabled(),
                    data.reminderHoursBefore()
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
                "active",
                data.description(),
                data.addressLine(),
                data.neighborhood(),
                data.instagramHandle(),
                data.accentColor(),
                null,
                data.bookingSlotIntervalMinutes(),
                data.minBookingNoticeMinutes(),
                data.maxBookingAdvanceDays(),
                data.cancellationDeadlineHours(),
                data.reminderEnabled(),
                data.reminderHoursBefore()
        );
    }

    @Transactional(readOnly = true)
    public BarbershopResponse getMine(AccountPrincipal principal) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        return barbershopRepository.findById(access.barbershopId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));
    }

    @Transactional
    public BarbershopResponse updateMine(AccountPrincipal principal, BarbershopUpsertRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        BarbershopResponse existing = barbershopRepository.findById(access.barbershopId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));

        String fallbackAccent = existing.accentColor() != null && !existing.accentColor().isBlank()
                ? existing.accentColor()
                : DEFAULT_ACCENT_COLOR;
        ValidatedBarbershopData data = validate(
                request,
                fallbackAccent,
                existing.bookingSlotIntervalMinutes(),
                existing.minBookingNoticeMinutes(),
                existing.maxBookingAdvanceDays(),
                existing.cancellationDeadlineHours(),
                existing.reminderEnabled(),
                existing.reminderHoursBefore()
        );
        UUID barbershopId = access.barbershopId();
        if (barbershopRepository.existsBySlugIgnoreCaseExcludingId(data.slug(), barbershopId)) {
            throw duplicateSlugException();
        }

        try {
            barbershopRepository.updateBarbershop(
                    barbershopId,
                    data.name(),
                    data.city(),
                    data.state(),
                    data.phone(),
                    data.slug(),
                    data.description(),
                    data.addressLine(),
                    data.neighborhood(),
                    data.instagramHandle(),
                    data.accentColor(),
                    data.bookingSlotIntervalMinutes(),
                    data.minBookingNoticeMinutes(),
                    data.maxBookingAdvanceDays(),
                    data.cancellationDeadlineHours(),
                    data.reminderEnabled(),
                    data.reminderHoursBefore()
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
                existing.status(),
                data.description(),
                data.addressLine(),
                data.neighborhood(),
                data.instagramHandle(),
                data.accentColor(),
                existing.logoUrl(),
                data.bookingSlotIntervalMinutes(),
                data.minBookingNoticeMinutes(),
                data.maxBookingAdvanceDays(),
                data.cancellationDeadlineHours(),
                data.reminderEnabled(),
                data.reminderHoursBefore()
        );
    }

    public static String normalizePhone(String rawPhone) {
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

    private static ValidatedBarbershopData validate(
            BarbershopUpsertRequest request,
            String fallbackAccentColor,
            int fallbackSlotInterval,
            int fallbackMinNotice,
            int fallbackMaxAdvanceDays,
            int fallbackCancelDeadlineHours,
            boolean fallbackReminderEnabled,
            int fallbackReminderHoursBefore
    ) {
        String name = normalizeText(request.name(), 2, 160, "INVALID_NAME",
                "O nome da barbearia deve ter entre 2 e 160 caracteres.");
        String city = normalizeText(request.city(), 2, 100, "INVALID_CITY",
                "A cidade deve ter entre 2 e 100 caracteres.");
        String state = normalizeState(request.state());
        String phone = normalizePhone(request.phone());
        String slug = validateSlug(request.slug());
        String description = normalizeOptionalText(request.description(), 500, "INVALID_DESCRIPTION",
                "A descrição da barbearia deve ter no máximo 500 caracteres.");
        String addressLine = normalizeOptionalText(request.addressLine(), 200, "INVALID_ADDRESS_LINE",
                "O endereço deve ter no máximo 200 caracteres.");
        String neighborhood = normalizeOptionalText(request.neighborhood(), 100, "INVALID_NEIGHBORHOOD",
                "O bairro deve ter no máximo 100 caracteres.");
        String instagramHandle = normalizeInstagramHandle(request.instagramHandle());
        String accentColor = normalizeAccentColor(request.accentColor(), fallbackAccentColor);

        int slotInterval = request.bookingSlotIntervalMinutes() == null
                ? fallbackSlotInterval
                : request.bookingSlotIntervalMinutes();
        if (!ALLOWED_SLOT_INTERVALS.contains(slotInterval)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BOOKING_INTERVAL",
                    "O intervalo da agenda deve ser de 15, 20, 30 ou 60 minutos."
            );
        }

        int minNotice = request.minBookingNoticeMinutes() == null
                ? fallbackMinNotice
                : request.minBookingNoticeMinutes();
        if (minNotice < 0 || minNotice > 1440) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BOOKING_NOTICE",
                    "A antecedência mínima deve ficar entre 0 e 1440 minutos."
            );
        }

        int maxAdvanceDays = request.maxBookingAdvanceDays() == null
                ? fallbackMaxAdvanceDays
                : request.maxBookingAdvanceDays();
        if (maxAdvanceDays < 1 || maxAdvanceDays > 90) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BOOKING_ADVANCE",
                    "A janela máxima de agendamento deve ficar entre 1 e 90 dias."
            );
        }

        int cancellationDeadlineHours = request.cancellationDeadlineHours() == null
                ? fallbackCancelDeadlineHours
                : request.cancellationDeadlineHours();
        if (cancellationDeadlineHours < 0 || cancellationDeadlineHours > 72) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CANCELLATION_DEADLINE",
                    "O prazo limite para cancelamento deve ficar entre 0 e 72 horas."
            );
        }

        boolean reminderEnabled = request.reminderEnabled() == null
                ? fallbackReminderEnabled
                : request.reminderEnabled();

        int reminderHoursBefore = request.reminderHoursBefore() == null
                ? fallbackReminderHoursBefore
                : request.reminderHoursBefore();
        if (reminderHoursBefore < 1 || reminderHoursBefore > 24) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REMINDER_HOURS",
                    "O envio do lembrete automático deve ficar entre 1 e 24 horas antes."
            );
        }

        return new ValidatedBarbershopData(
                name,
                city,
                state,
                phone,
                slug,
                description,
                addressLine,
                neighborhood,
                instagramHandle,
                accentColor,
                slotInterval,
                minNotice,
                maxAdvanceDays,
                cancellationDeadlineHours,
                reminderEnabled,
                reminderHoursBefore
        );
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

    private static String normalizeOptionalText(String raw, int max, String code, String message) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        return trimmed;
    }

    private static String normalizeInstagramHandle(String rawInstagram) {
        if (rawInstagram == null || rawInstagram.isBlank()) {
            return null;
        }
        String value = rawInstagram.trim();
        if (value.startsWith("@")) {
            value = value.substring(1).trim();
        } else {
            Matcher urlMatcher = INSTAGRAM_URL_PATTERN.matcher(value);
            if (urlMatcher.matches()) {
                value = urlMatcher.group(1);
            }
        }
        if (!INSTAGRAM_HANDLE_PATTERN.matcher(value).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_INSTAGRAM",
                    "Informe um usuário do Instagram válido (até 30 caracteres: letras, números, ponto e sublinhado)."
            );
        }
        return value;
    }

    private static String normalizeAccentColor(String rawAccentColor, String fallbackAccentColor) {
        if (rawAccentColor == null || rawAccentColor.isBlank()) {
            return fallbackAccentColor;
        }
        String normalized = rawAccentColor.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_ACCENT_COLORS.contains(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_ACCENT_COLOR",
                    "Escolha uma cor de destaque válida entre as opções disponíveis."
            );
        }
        return normalized;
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

    private record ValidatedBarbershopData(
            String name,
            String city,
            String state,
            String phone,
            String slug,
            String description,
            String addressLine,
            String neighborhood,
            String instagramHandle,
            String accentColor,
            int bookingSlotIntervalMinutes,
            int minBookingNoticeMinutes,
            int maxBookingAdvanceDays,
            int cancellationDeadlineHours,
            boolean reminderEnabled,
            int reminderHoursBefore
    ) {
    }
}

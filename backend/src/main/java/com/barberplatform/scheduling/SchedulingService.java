package com.barberplatform.scheduling;

import com.barberplatform.barbershops.BarbershopAccess;
import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.barbershops.BarbershopService;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.notifications.NotificationProperties;
import com.barberplatform.scheduling.SchedulingRepository.AppointmentRecord;
import com.barberplatform.scheduling.SchedulingRepository.BarberSummaryRecord;
import com.barberplatform.scheduling.SchedulingRepository.DayHoursRecord;
import com.barberplatform.scheduling.SchedulingRepository.OccupiedInterval;
import com.barberplatform.scheduling.SchedulingRepository.ServiceSummaryRecord;
import com.barberplatform.scheduling.SchedulingRepository.ShopSchedulingConfig;
import com.barberplatform.scheduling.SchedulingRepository.TimeBlockOwnerRecord;
import com.barberplatform.scheduling.api.BarbershopAppointmentListResponse;
import com.barberplatform.scheduling.api.BarbershopReportsResponse;
import com.barberplatform.scheduling.api.CancelPublicAppointmentRequest;
import com.barberplatform.scheduling.api.CreateManualAppointmentRequest;
import com.barberplatform.scheduling.api.CreatePublicAppointmentRequest;
import com.barberplatform.scheduling.api.CreateTimeBlockRequest;
import com.barberplatform.scheduling.api.PublicAppointmentResponse;
import com.barberplatform.scheduling.api.PublicAvailabilityResponse;
import com.barberplatform.scheduling.api.StaffAppointmentResponse;
import com.barberplatform.scheduling.api.TimeBlockListResponse;
import com.barberplatform.scheduling.api.TimeBlockResponse;
import com.barberplatform.scheduling.api.UpdateAppointmentStatusRequest;
import com.barberplatform.shared.api.ApiException;
import com.barberplatform.shared.notifications.NotificationDispatchPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Regras de negócio para disponibilidade pública, reservas online/manuais,
 * bloqueios de agenda, cancelamentos, isolamento de equipe e relatórios.
 */
@Service
public class SchedulingService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern TIME_PATTERN = Pattern.compile("^(?:[01]\\d|2[0-3]):[0-5]\\d$");
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_BR_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_BR_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");
    private static final Set<String> VALID_STATUSES = Set.of("confirmed", "completed", "cancelled", "no_show");
    private static final Set<String> STAFF_TERMINAL_STATUSES = Set.of("completed", "no_show", "cancelled");
    private static final int MAX_REPORT_DAYS = 366;
    private static final int MAX_APPOINTMENT_RANGE_DAYS = 90;
    private static final int MAX_BOOKING_CODE_RETRIES = 5;

    private final SchedulingRepository repository;
    private final BarbershopAccessResolver accessResolver;
    private final NotificationDispatchPort notificationDispatchPort;
    private final NotificationProperties notificationProperties;
    private final Clock businessClock;
    private final TransactionTemplate requiresNewTransaction;

    public SchedulingService(
            SchedulingRepository repository,
            BarbershopAccessResolver accessResolver,
            NotificationDispatchPort notificationDispatchPort,
            NotificationProperties notificationProperties,
            Clock businessClock,
            PlatformTransactionManager transactionManager
    ) {
        this.repository = repository;
        this.accessResolver = accessResolver;
        this.notificationDispatchPort = notificationDispatchPort;
        this.notificationProperties = notificationProperties;
        this.businessClock = businessClock;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewTransaction = template;
    }

    @Transactional(readOnly = true)
    public PublicAvailabilityResponse getPublicAvailability(
            String rawSlug,
            String rawServiceId,
            String rawDate,
            String rawBarberId
    ) {
        ShopSchedulingConfig shop = requireAvailablePublicShop(rawSlug);
        UUID serviceId = parseRequiredUuid(rawServiceId, "INVALID_SERVICE_ID", "Selecione um serviço válido.");
        LocalDate date = parseRequiredDate(rawDate, "INVALID_DATE", "Informe uma data válida no formato AAAA-MM-DD.");
        UUID optionalBarberId = parseOptionalUuid(rawBarberId, "INVALID_BARBER_ID", "Profissional inválido.");

        ServiceSummaryRecord service = repository.findServiceById(shop.id(), serviceId)
                .filter(ServiceSummaryRecord::active)
                .orElseThrow(SchedulingService::serviceNotFound);

        List<BarberSummaryRecord> eligibleBarbers = resolveEligibleActiveBarbers(
                shop.id(),
                serviceId,
                optionalBarberId,
                true
        );

        ZoneId zone = businessClock.getZone();
        LocalDate today = LocalDate.now(businessClock);
        LocalDate maxAllowedDate = today.plusDays(shop.maxBookingAdvanceDays());

        if (date.isBefore(today) || date.isAfter(maxAllowedDate) || eligibleBarbers.isEmpty()) {
            return new PublicAvailabilityResponse(
                    date,
                    service.id().toString(),
                    service.durationMinutes(),
                    shop.bookingSlotIntervalMinutes(),
                    shop.minBookingNoticeMinutes(),
                    shop.maxBookingAdvanceDays(),
                    shop.cancellationDeadlineHours(),
                    List.of()
            );
        }

        int dayOfWeek = date.getDayOfWeek().getValue();
        Optional<DayHoursRecord> shopDayHours = repository.findBarbershopHoursForDay(shop.id(), dayOfWeek);
        Map<UUID, DayHoursRecord> customBarberHours = repository.findBarberHoursForDayByBarbershop(shop.id(), dayOfWeek);

        OffsetDateTime dayStart = date.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime dayEnd = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        OffsetDateTime minAllowedStart = now.plusMinutes(shop.minBookingNoticeMinutes());

        List<OccupiedInterval> confirmedAppointments = repository.findConfirmedAppointmentsOverlapping(shop.id(), dayStart, dayEnd);
        List<OccupiedInterval> timeBlocks = repository.findTimeBlocksOverlapping(shop.id(), dayStart, dayEnd);

        Map<OffsetDateTime, SlotBucket> slotBuckets = new LinkedHashMap<>();

        for (BarberSummaryRecord barber : eligibleBarbers) {
            DayHoursRecord effectiveDay = resolveEffectiveDay(barber, shopDayHours, customBarberHours);
            if (effectiveDay == null || !effectiveDay.isOpen()
                    || effectiveDay.openTime() == null || effectiveDay.closeTime() == null) {
                continue;
            }

            LocalDateTime cursor = date.atTime(effectiveDay.openTime());
            LocalDateTime closeLdt = date.atTime(effectiveDay.closeTime());
            LocalDateTime breakStart = effectiveDay.breakStartTime() == null ? null : date.atTime(effectiveDay.breakStartTime());
            LocalDateTime breakEnd = effectiveDay.breakEndTime() == null ? null : date.atTime(effectiveDay.breakEndTime());

            while (!cursor.plusMinutes(service.durationMinutes()).isAfter(closeLdt)) {
                LocalDateTime candidateEndLdt = cursor.plusMinutes(service.durationMinutes());
                if (!overlapsBreak(cursor, candidateEndLdt, breakStart, breakEnd)) {
                    OffsetDateTime startsAt = cursor.atZone(zone).toOffsetDateTime();
                    if (!startsAt.isBefore(minAllowedStart)) {
                        OffsetDateTime endsAt = candidateEndLdt.atZone(zone).toOffsetDateTime();
                        if (!isBarberBusy(barber.id(), startsAt, endsAt, confirmedAppointments, timeBlocks)) {
                            String formattedTime = cursor.toLocalTime().format(TIME_FORMATTER);
                            SlotBucket bucket = slotBuckets.computeIfAbsent(
                                    startsAt,
                                    key -> new SlotBucket(startsAt, endsAt, formattedTime, new ArrayList<>())
                            );
                            bucket.barberIds().add(barber.id().toString());
                        }
                    }
                }
                cursor = cursor.plusMinutes(shop.bookingSlotIntervalMinutes());
            }
        }

        List<PublicAvailabilityResponse.AvailabilitySlot> slots = slotBuckets.values().stream()
                .sorted(Comparator.comparing(SlotBucket::startsAt))
                .map(bucket -> new PublicAvailabilityResponse.AvailabilitySlot(
                        bucket.startsAt(),
                        bucket.endsAt(),
                        bucket.time(),
                        List.copyOf(bucket.barberIds())
                ))
                .toList();

        return new PublicAvailabilityResponse(
                date,
                service.id().toString(),
                service.durationMinutes(),
                shop.bookingSlotIntervalMinutes(),
                shop.minBookingNoticeMinutes(),
                shop.maxBookingAdvanceDays(),
                shop.cancellationDeadlineHours(),
                slots
        );
    }

    public PublicAppointmentResponse createPublicAppointment(
            String rawSlug,
            CreatePublicAppointmentRequest request
    ) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Informe os dados do agendamento.");
        }

        ShopSchedulingConfig shop = requireAvailablePublicShop(rawSlug);
        UUID serviceId = parseRequiredUuid(request.serviceId(), "INVALID_SERVICE_ID", "Selecione um serviço válido.");
        UUID requestedBarberId = parseOptionalUuid(request.barberId(), "INVALID_BARBER_ID", "Profissional inválido.");
        LocalDate date = parseRequiredDate(request.date(), "INVALID_DATE", "Informe uma data válida no formato AAAA-MM-DD.");
        LocalTime time = parseRequiredTime(request.time());

        String customerName = normalizeCustomerName(request.customerName());
        String customerPhone = BarbershopService.normalizePhone(request.customerPhone());
        String customerEmail = normalizeCustomerEmail(request.customerEmail());
        String notes = normalizeOptionalText(request.notes(), 400, "INVALID_NOTES",
                "A observação deve ter no máximo 400 caracteres.");

        ServiceSummaryRecord service = repository.findServiceById(shop.id(), serviceId)
                .filter(ServiceSummaryRecord::active)
                .orElseThrow(SchedulingService::serviceNotFound);

        ZoneId zone = businessClock.getZone();
        LocalDate today = LocalDate.now(businessClock);
        LocalDate maxAllowedDate = today.plusDays(shop.maxBookingAdvanceDays());

        if (date.isBefore(today)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BOOKING_IN_PAST",
                    "Não é possível agendar em uma data passada."
            );
        }
        if (date.isAfter(maxAllowedDate)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BOOKING_OUTSIDE_ADVANCE_WINDOW",
                    "A data escolhida ultrapassa o limite de %d dia(s) para agendamento antecipado."
                            .formatted(shop.maxBookingAdvanceDays())
            );
        }

        LocalDateTime startLdt = date.atTime(time);
        LocalDateTime endLdt = startLdt.plusMinutes(service.durationMinutes());
        OffsetDateTime startsAt = startLdt.atZone(zone).toOffsetDateTime();
        OffsetDateTime endsAt = endLdt.atZone(zone).toOffsetDateTime();
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        if (startsAt.isBefore(now.plusMinutes(shop.minBookingNoticeMinutes()))) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "BOOKING_NOTICE_REQUIRED",
                    "Este horário exige antecedência mínima de %d minuto(s)."
                            .formatted(shop.minBookingNoticeMinutes())
            );
        }

        int dayOfWeek = date.getDayOfWeek().getValue();
        Optional<DayHoursRecord> shopDayHours = repository.findBarbershopHoursForDay(shop.id(), dayOfWeek);
        Map<UUID, DayHoursRecord> customBarberHours = repository.findBarberHoursForDayByBarbershop(shop.id(), dayOfWeek);

        List<BarberSummaryRecord> eligibleBarbers = resolveEligibleActiveBarbers(
                shop.id(),
                serviceId,
                requestedBarberId,
                true
        );

        List<BarberSummaryRecord> workingBarbers = eligibleBarbers.stream()
                .filter(barber -> fitsWorkingHours(
                        resolveEffectiveDay(barber, shopDayHours, customBarberHours),
                        date,
                        startLdt,
                        endLdt
                ))
                .toList();

        if (workingBarbers.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "OUTSIDE_BUSINESS_HOURS",
                    "O profissional não atende neste dia ou horário."
            );
        }

        List<BarberSummaryRecord> candidates;
        if (requestedBarberId != null) {
            candidates = workingBarbers;
        } else {
            OffsetDateTime dayStart = date.atStartOfDay(zone).toOffsetDateTime();
            OffsetDateTime dayEnd = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
            List<OccupiedInterval> confirmedAppointments =
                    repository.findConfirmedAppointmentsOverlapping(shop.id(), startsAt, endsAt);
            List<OccupiedInterval> timeBlocks =
                    repository.findTimeBlocksOverlapping(shop.id(), startsAt, endsAt);

            List<BarberSummaryRecord> freeBarbers = workingBarbers.stream()
                    .filter(barber -> !isBarberBusy(barber.id(), startsAt, endsAt, confirmedAppointments, timeBlocks))
                    .toList();

            if (freeBarbers.isEmpty()) {
                throw timeSlotUnavailable();
            }

            Map<UUID, Long> dailyCounts = repository.countConfirmedAppointmentsByBarberInRange(shop.id(), dayStart, dayEnd);
            candidates = freeBarbers.stream()
                    .sorted(Comparator
                            .comparingLong((BarberSummaryRecord b) -> dailyCounts.getOrDefault(b.id(), 0L))
                            .thenComparingInt(BarberSummaryRecord::displayOrder)
                            .thenComparing(b -> b.name().toLowerCase(Locale.ROOT))
                            .thenComparing(BarberSummaryRecord::id))
                    .toList();
        }

        CreatedAppointmentResult created = attemptAppointmentInsert(
                shop,
                service,
                candidates,
                "public_online",
                startsAt,
                endsAt,
                customerName,
                customerPhone,
                customerEmail,
                notes,
                null
        );

        dispatchBookingConfirmedNotifications(
                shop,
                created.appointment(),
                created.rawManagementToken(),
                true
        );

        return toPublicResponse(shop, created.appointment(), created.rawManagementToken(), true);
    }

    @Transactional(readOnly = true)
    public PublicAppointmentResponse lookupPublicAppointment(
            String rawSlug,
            String rawToken,
            String rawCode,
            String rawEmail
    ) {
        ShopSchedulingConfig shop = requireAvailablePublicShop(rawSlug);
        LookupCriteria criteria = parseLookupCriteria(rawToken, rawCode, rawEmail);

        AppointmentRecord appointment;
        if (criteria.isByToken()) {
            appointment = repository.findAppointmentByTokenHash(
                            shop.id(),
                            SchedulingTokens.sha256Hex(criteria.token()),
                            false
                    )
                    .orElseThrow(SchedulingService::appointmentNotFound);
            return toPublicResponse(shop, appointment, criteria.token(), true);
        }

        appointment = repository.findAppointmentByCodeAndEmail(
                        shop.id(),
                        criteria.bookingCode(),
                        criteria.email(),
                        false
                )
                .orElseThrow(SchedulingService::appointmentNotFound);
        return toPublicResponse(shop, appointment, null, false);
    }

    @Transactional
    public PublicAppointmentResponse cancelPublicAppointment(
            String rawSlug,
            CancelPublicAppointmentRequest request
    ) {
        if (request == null) {
            throw invalidLookup();
        }
        ShopSchedulingConfig shop = requireAvailablePublicShop(rawSlug);
        LookupCriteria criteria = parseLookupCriteria(request.token(), request.code(), request.email());
        String reason = normalizeOptionalText(request.reason(), 300, "INVALID_CANCELLATION_REASON",
                "O motivo do cancelamento deve ter no máximo 300 caracteres.");

        AppointmentRecord appointment;
        if (criteria.isByToken()) {
            appointment = repository.findAppointmentByTokenHash(
                            shop.id(),
                            SchedulingTokens.sha256Hex(criteria.token()),
                            true
                    )
                    .orElseThrow(SchedulingService::appointmentNotFound);
        } else {
            appointment = repository.findAppointmentByCodeAndEmail(
                            shop.id(),
                            criteria.bookingCode(),
                            criteria.email(),
                            true
                    )
                    .orElseThrow(SchedulingService::appointmentNotFound);
        }

        if (!"confirmed".equals(appointment.status())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "APPOINTMENT_NOT_CANCELLABLE",
                    "Este agendamento não está mais confirmado e não pode ser cancelado."
            );
        }

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        OffsetDateTime deadlineAt = appointment.startsAt().minusHours(shop.cancellationDeadlineHours());
        if (now.isAfter(deadlineAt)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CANCELLATION_WINDOW_CLOSED",
                    "O prazo limite para cancelamento online (%d hora(s) antes do horário) já foi encerrado. Entre em contato com a barbearia."
                            .formatted(shop.cancellationDeadlineHours())
            );
        }

        int updated = repository.updateAppointmentToCancelled(
                shop.id(),
                appointment.id(),
                "customer",
                reason,
                now
        );
        if (updated != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "APPOINTMENT_NOT_CANCELLABLE",
                    "Este agendamento não está mais confirmado e não pode ser cancelado."
            );
        }

        AppointmentRecord reloaded = repository.findAppointmentById(shop.id(), appointment.id(), false)
                .orElseThrow(SchedulingService::appointmentNotFound);

        dispatchBookingCancelledNotifications(shop, reloaded, "customer");

        return toPublicResponse(
                shop,
                reloaded,
                criteria.isByToken() ? criteria.token() : null,
                criteria.isByToken()
        );
    }

    @Transactional(readOnly = true)
    public BarbershopAppointmentListResponse listBarbershopAppointments(
            AccountPrincipal principal,
            LocalDate rawFrom,
            LocalDate rawTo,
            String rawBarberId,
            String rawStatus
    ) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        LocalDate today = LocalDate.now(businessClock);
        LocalDate from = rawFrom != null ? rawFrom : today;
        LocalDate to = rawTo != null ? rawTo : (rawFrom != null ? rawFrom : today.plusDays(6));

        validateDateRange(from, to, MAX_APPOINTMENT_RANGE_DAYS);

        UUID requestedBarberId = parseOptionalUuid(rawBarberId, "INVALID_BARBER_ID", "Identificador de barbeiro inválido.");
        UUID effectiveBarberId = resolveEffectiveBarberFilter(access, requestedBarberId);
        String status = normalizeOptionalStatusFilter(rawStatus);

        ZoneId zone = businessClock.getZone();
        OffsetDateTime fromStart = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toEndExclusive = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        List<StaffAppointmentResponse> items = repository
                .listAppointments(access.barbershopId(), fromStart, toEndExclusive, effectiveBarberId, status)
                .stream()
                .map(this::toStaffResponse)
                .toList();

        return new BarbershopAppointmentListResponse(from, to, items);
    }

    public StaffAppointmentResponse createManualAppointment(
            AccountPrincipal principal,
            CreateManualAppointmentRequest request
    ) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Informe os dados do agendamento.");
        }
        BarbershopAccess access = accessResolver.resolveForOperationalWrite(principal, true);
        ShopSchedulingConfig shop = repository.findShopConfigById(access.barbershopId())
                .orElseThrow(SchedulingService::barbershopNotFound);

        UUID serviceId = parseRequiredUuid(request.serviceId(), "INVALID_SERVICE_ID", "Selecione um serviço válido.");
        UUID requestedBarberId = parseOptionalUuid(request.barberId(), "INVALID_BARBER_ID", "Selecione um profissional válido.");

        UUID targetBarberId;
        if (access.isBarber()) {
            UUID ownBarberId = requireOwnBarberId(access);
            if (requestedBarberId != null && !requestedBarberId.equals(ownBarberId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Você só pode registrar agendamentos na sua própria agenda."
                );
            }
            targetBarberId = ownBarberId;
        } else {
            if (requestedBarberId == null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_BARBER_ID",
                        "Selecione o profissional para o agendamento manual."
                );
            }
            targetBarberId = requestedBarberId;
        }

        LocalDate date = parseRequiredDate(request.date(), "INVALID_DATE", "Informe uma data válida no formato AAAA-MM-DD.");
        LocalTime time = parseRequiredTime(request.time());
        String customerName = normalizeCustomerName(request.customerName());
        String customerPhone = BarbershopService.normalizePhone(request.customerPhone());
        String customerEmail = normalizeCustomerEmail(request.customerEmail());
        String notes = normalizeOptionalText(request.notes(), 400, "INVALID_NOTES",
                "A observação deve ter no máximo 400 caracteres.");

        ServiceSummaryRecord service = repository.findServiceById(shop.id(), serviceId)
                .orElseThrow(SchedulingService::serviceNotFound);
        if (!service.active()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SERVICE_INACTIVE",
                    "Não é possível agendar um serviço inativo."
            );
        }

        List<BarberSummaryRecord> eligible = resolveEligibleActiveBarbers(
                shop.id(),
                serviceId,
                targetBarberId,
                false
        );

        ZoneId zone = businessClock.getZone();
        LocalDateTime startLdt = date.atTime(time);
        LocalDateTime endLdt = startLdt.plusMinutes(service.durationMinutes());
        OffsetDateTime startsAt = startLdt.atZone(zone).toOffsetDateTime();
        OffsetDateTime endsAt = endLdt.atZone(zone).toOffsetDateTime();

        CreatedAppointmentResult created = attemptAppointmentInsert(
                shop,
                service,
                eligible,
                "manual_panel",
                startsAt,
                endsAt,
                customerName,
                customerPhone,
                customerEmail,
                notes,
                principal.id()
        );

        dispatchBookingConfirmedNotifications(
                shop,
                created.appointment(),
                created.rawManagementToken(),
                false
        );

        return toStaffResponse(created.appointment());
    }

    @Transactional
    public StaffAppointmentResponse updateAppointmentStatus(
            AccountPrincipal principal,
            UUID appointmentId,
            UpdateAppointmentStatusRequest request
    ) {
        if (request == null || request.status() == null || request.status().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_APPOINTMENT_STATUS",
                    "Informe o novo status do agendamento."
            );
        }

        BarbershopAccess access = accessResolver.resolveForOperationalWrite(principal, true);
        ShopSchedulingConfig shop = repository.findShopConfigById(access.barbershopId())
                .orElseThrow(SchedulingService::barbershopNotFound);

        String targetStatus = request.status().trim().toLowerCase(Locale.ROOT);
        if (!STAFF_TERMINAL_STATUSES.contains(targetStatus)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_APPOINTMENT_STATUS",
                    "Status permitido: completed, no_show ou cancelled."
            );
        }

        String reason = normalizeOptionalText(
                request.reason(),
                300,
                "INVALID_CANCELLATION_REASON",
                "O motivo deve ter no máximo 300 caracteres."
        );

        AppointmentRecord appointment = repository.findAppointmentById(access.barbershopId(), appointmentId, true)
                .orElseThrow(SchedulingService::appointmentNotFound);

        if (access.isBarber() && !appointment.barberId().equals(requireOwnBarberId(access))) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Você só pode alterar agendamentos da sua própria agenda."
            );
        }

        if (!"confirmed".equals(appointment.status())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATUS_TRANSITION",
                    "Apenas agendamentos confirmados podem ter o status alterado."
            );
        }

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        int updated;
        if ("cancelled".equals(targetStatus)) {
            updated = repository.updateAppointmentToCancelled(
                    access.barbershopId(),
                    appointmentId,
                    "barbershop_staff",
                    reason,
                    now
            );
        } else {
            updated = repository.updateAppointmentTerminalStatus(
                    access.barbershopId(),
                    appointmentId,
                    targetStatus,
                    now
            );
        }

        if (updated != 1) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATUS_TRANSITION",
                    "Apenas agendamentos confirmados podem ter o status alterado."
            );
        }

        AppointmentRecord reloaded = repository.findAppointmentById(access.barbershopId(), appointmentId, false)
                .orElseThrow(SchedulingService::appointmentNotFound);

        if ("cancelled".equals(targetStatus)) {
            dispatchBookingCancelledNotifications(shop, reloaded, "barbershop_staff");
        }

        return toStaffResponse(reloaded);
    }

    @Transactional(readOnly = true)
    public TimeBlockListResponse listTimeBlocks(
            AccountPrincipal principal,
            LocalDate rawFrom,
            LocalDate rawTo,
            String rawBarberId
    ) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        UUID requestedBarberId = parseOptionalUuid(rawBarberId, "INVALID_BARBER_ID", "Identificador de barbeiro inválido.");

        OffsetDateTime fromStart = null;
        OffsetDateTime toEndExclusive = null;
        if (rawFrom != null || rawTo != null) {
            LocalDate from = rawFrom != null ? rawFrom : rawTo;
            LocalDate to = rawTo != null ? rawTo : rawFrom;
            validateDateRange(from, to, MAX_REPORT_DAYS);
            ZoneId zone = businessClock.getZone();
            fromStart = from.atStartOfDay(zone).toOffsetDateTime();
            toEndExclusive = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        }

        boolean barberScopedOnly = access.isBarber();
        UUID effectiveBarberId = barberScopedOnly
                ? resolveEffectiveBarberFilter(access, requestedBarberId)
                : requestedBarberId;

        List<TimeBlockResponse> items = repository
                .listTimeBlocks(access.barbershopId(), fromStart, toEndExclusive, effectiveBarberId, barberScopedOnly)
                .stream()
                .map(this::withBlockZone)
                .toList();

        return new TimeBlockListResponse(items);
    }

    @Transactional
    public TimeBlockResponse createTimeBlock(
            AccountPrincipal principal,
            CreateTimeBlockRequest request
    ) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME_BLOCK_RANGE", "Informe os dados do bloqueio.");
        }

        BarbershopAccess access = accessResolver.resolveForOperationalWrite(principal, true);
        UUID requestedBarberId = parseOptionalUuid(request.barberId(), "INVALID_BARBER_ID", "Profissional inválido.");

        UUID targetBarberId;
        if (access.isBarber()) {
            UUID ownBarberId = requireOwnBarberId(access);
            if (requestedBarberId == null) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Barbeiros podem criar bloqueios apenas na própria agenda."
                );
            }
            if (!requestedBarberId.equals(ownBarberId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Você não pode criar bloqueios na agenda de outro profissional."
                );
            }
            targetBarberId = ownBarberId;
        } else {
            targetBarberId = requestedBarberId;
        }

        String barberName = null;
        if (targetBarberId != null) {
            BarberSummaryRecord barber = repository.findBarberById(access.barbershopId(), targetBarberId)
                    .orElseThrow(SchedulingService::barberNotFound);
            barberName = barber.name();
        }

        String reason = normalizeRequiredText(
                request.reason(),
                2,
                200,
                "INVALID_BLOCK_REASON",
                "Informe o motivo do bloqueio (entre 2 e 200 caracteres)."
        );

        ParsedTimeRange range = parseBlockRange(request);
        if (!range.endsAt().isAfter(range.startsAt())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIME_BLOCK_RANGE",
                    "O término do bloqueio deve ser posterior ao início."
            );
        }

        UUID blockId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        repository.insertTimeBlock(
                blockId,
                access.barbershopId(),
                targetBarberId,
                range.startsAt(),
                range.endsAt(),
                reason,
                principal.id(),
                now
        );

        return withBlockZone(new TimeBlockResponse(
                blockId.toString(),
                targetBarberId == null ? null : targetBarberId.toString(),
                barberName,
                range.startsAt(),
                range.endsAt(),
                reason,
                now
        ));
    }

    @Transactional
    public void deleteTimeBlock(AccountPrincipal principal, UUID blockId) {
        BarbershopAccess access = accessResolver.resolveForOperationalWrite(principal, true);
        TimeBlockOwnerRecord block = repository.findTimeBlockById(access.barbershopId(), blockId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "TIME_BLOCK_NOT_FOUND",
                        "Bloqueio de agenda não encontrado."
                ));

        if (access.isBarber()) {
            UUID ownBarberId = requireOwnBarberId(access);
            if (block.barberId() == null || !block.barberId().equals(ownBarberId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Você só pode remover bloqueios da sua própria agenda."
                );
            }
        }

        int deleted = repository.deleteTimeBlock(access.barbershopId(), blockId);
        if (deleted == 0) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "TIME_BLOCK_NOT_FOUND",
                    "Bloqueio de agenda não encontrado."
            );
        }
    }

    @Transactional(readOnly = true)
    public BarbershopReportsResponse getReports(
            AccountPrincipal principal,
            LocalDate rawFrom,
            LocalDate rawTo
    ) {
        BarbershopAccess access = accessResolver.resolveForManagementRead(principal);
        LocalDate today = LocalDate.now(businessClock);

        LocalDate to = rawTo != null ? rawTo : today;
        LocalDate from = rawFrom != null ? rawFrom : to.minusDays(29);
        validateDateRange(from, to, MAX_REPORT_DAYS);

        ZoneId zone = businessClock.getZone();
        OffsetDateTime fromStart = from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toEndExclusive = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

        BarbershopReportsResponse.ReportSummary summary =
                repository.aggregateReportSummary(access.barbershopId(), fromStart, toEndExclusive);
        List<SchedulingRepository.RawServiceReportRow> rawTopServices =
                repository.aggregateTopServices(access.barbershopId(), fromStart, toEndExclusive);
        long shareDenominator = summary.completedAppointments() > 0
                ? summary.completedAppointments()
                : summary.totalAppointments();
        List<BarbershopReportsResponse.ServiceReportItem> topServices = rawTopServices.stream()
                .map(row -> {
                    long numerator = summary.completedAppointments() > 0 ? row.completedCount() : row.totalCount();
                    double sharePercent = shareDenominator > 0
                            ? Math.round((numerator * 1000.0) / shareDenominator) / 10.0
                            : 0.0;
                    return new BarbershopReportsResponse.ServiceReportItem(
                            row.serviceId(),
                            row.serviceName(),
                            row.completedCount(),
                            row.totalCount(),
                            row.revenueMinor(),
                            sharePercent
                    );
                })
                .toList();
        List<BarbershopReportsResponse.BarberReportItem> barberPerformance =
                repository.aggregateBarberPerformance(access.barbershopId(), fromStart, toEndExclusive);
        Map<LocalDate, BarbershopReportsResponse.DailyReportPoint> byDate =
                repository.aggregateDailySeriesByDate(access.barbershopId(), fromStart, toEndExclusive, zone.getId());

        List<BarbershopReportsResponse.DailyReportPoint> dailySeries = from.datesUntil(to.plusDays(1))
                .map(day -> byDate.getOrDefault(day, new BarbershopReportsResponse.DailyReportPoint(
                        day, 0L, 0L, 0L, 0L, 0L
                )))
                .toList();

        return new BarbershopReportsResponse(
                from,
                to,
                summary,
                topServices,
                barberPerformance,
                dailySeries
        );
    }

    private CreatedAppointmentResult attemptAppointmentInsert(
            ShopSchedulingConfig shop,
            ServiceSummaryRecord service,
            List<BarberSummaryRecord> candidateBarbers,
            String source,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String customerName,
            String customerPhone,
            String customerEmail,
            String notes,
            UUID createdByUserId
    ) {
        String rawManagementToken = SchedulingTokens.generateManagementToken();
        String managementTokenHash = SchedulingTokens.sha256Hex(rawManagementToken);

        for (BarberSummaryRecord barber : candidateBarbers) {
            for (int codeAttempt = 0; codeAttempt < MAX_BOOKING_CODE_RETRIES; codeAttempt++) {
                UUID appointmentId = UUID.randomUUID();
                String bookingCode = SchedulingTokens.generateBookingCode();
                OffsetDateTime now = OffsetDateTime.now(businessClock);

                try {
                    AppointmentRecord inserted = requiresNewTransaction.execute(status -> {
                        // Serializa inserções simultâneas do mesmo barbeiro evitando deadlock no índice GiST.
                        repository.lockBarberForBooking(barber.id());
                        // Confere novamente bloqueios e cadastro ativo dentro da transação de gravação.
                        if (repository.existsOverlappingTimeBlock(shop.id(), barber.id(), startsAt, endsAt)) {
                            throw timeSlotUnavailable();
                        }
                        repository.insertAppointment(
                                appointmentId,
                                shop.id(),
                                barber.id(),
                                service.id(),
                                bookingCode,
                                managementTokenHash,
                                "confirmed",
                                source,
                                startsAt,
                                endsAt,
                                customerName,
                                customerPhone,
                                customerEmail,
                                notes,
                                service.name(),
                                service.durationMinutes(),
                                service.priceMinor(),
                                barber.name(),
                                createdByUserId,
                                now
                        );
                        return new AppointmentRecord(
                                appointmentId,
                                shop.id(),
                                barber.id(),
                                service.id(),
                                bookingCode,
                                "confirmed",
                                source,
                                startsAt,
                                endsAt,
                                customerName,
                                customerPhone,
                                customerEmail,
                                notes,
                                service.name(),
                                service.durationMinutes(),
                                service.priceMinor(),
                                barber.name(),
                                null,
                                null,
                                null,
                                now
                        );
                    });

                    if (inserted != null) {
                        return new CreatedAppointmentResult(inserted, rawManagementToken);
                    }
                } catch (ApiException exception) {
                    if ("TIME_SLOT_UNAVAILABLE".equals(exception.code())) {
                        break;
                    }
                    throw exception;
                } catch (DataIntegrityViolationException exception) {
                    if (isOverlapConstraintViolation(exception)) {
                        // Tenta o próximo profissional disponível quando o cliente escolheu "Qualquer profissional".
                        break;
                    }
                    if (exception instanceof DuplicateKeyException && isBookingCodeCollision(exception)) {
                        continue;
                    }
                    throw exception;
                } catch (PessimisticLockingFailureException exception) {
                    if (isOverlapOrDeadlockViolation(exception)) {
                        break;
                    }
                    throw exception;
                }
            }
        }

        throw timeSlotUnavailable();
    }

    private ShopSchedulingConfig requireAvailablePublicShop(String rawSlug) {
        String slug = rawSlug == null ? "" : rawSlug.trim();
        if (slug.isEmpty()) {
            throw barbershopNotFound();
        }
        ShopSchedulingConfig shop = repository.findShopConfigBySlug(slug)
                .orElseThrow(SchedulingService::barbershopNotFound);

        if (!accessResolver.isOperationallyAvailableForPublic(shop.id(), shop.ownerUserId(), shop.status())) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "BARBERSHOP_UNAVAILABLE",
                    "Esta página está temporariamente indisponível."
            );
        }
        return shop;
    }

    private List<BarberSummaryRecord> resolveEligibleActiveBarbers(
            UUID barbershopId,
            UUID serviceId,
            UUID optionalBarberId,
            boolean treatInactiveBarberAsNotFound
    ) {
        if (optionalBarberId != null) {
            BarberSummaryRecord barber = repository.findBarberById(barbershopId, optionalBarberId)
                    .orElseThrow(SchedulingService::barberNotFound);
            if (!barber.active()) {
                if (treatInactiveBarberAsNotFound) {
                    throw barberNotFound();
                }
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BARBER_INACTIVE",
                        "Não é possível agendar com um barbeiro inativo."
                );
            }
            if (!barber.allServices() && !repository.doesBarberPerformService(barbershopId, barber.id(), serviceId)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "BARBER_SERVICE_MISMATCH",
                        "O profissional selecionado não realiza este serviço."
                );
            }
            return List.of(barber);
        }

        List<BarberSummaryRecord> activeBarbers = repository.findActiveBarbers(barbershopId);
        Map<UUID, Set<UUID>> serviceMap = repository.findBarberServiceIdsByBarbershop(barbershopId);
        return activeBarbers.stream()
                .filter(barber -> barber.allServices()
                        || serviceMap.getOrDefault(barber.id(), Set.of()).contains(serviceId))
                .toList();
    }

    private static DayHoursRecord resolveEffectiveDay(
            BarberSummaryRecord barber,
            Optional<DayHoursRecord> shopDayHours,
            Map<UUID, DayHoursRecord> customBarberHours
    ) {
        if (barber.usesBarbershopHours()) {
            return shopDayHours.orElse(null);
        }
        return customBarberHours.get(barber.id());
    }

    private static boolean fitsWorkingHours(
            DayHoursRecord day,
            LocalDate date,
            LocalDateTime startLdt,
            LocalDateTime endLdt
    ) {
        if (day == null || !day.isOpen() || day.openTime() == null || day.closeTime() == null) {
            return false;
        }
        LocalDateTime openLdt = date.atTime(day.openTime());
        LocalDateTime closeLdt = date.atTime(day.closeTime());
        if (startLdt.isBefore(openLdt) || endLdt.isAfter(closeLdt)) {
            return false;
        }
        LocalDateTime breakStart = day.breakStartTime() == null ? null : date.atTime(day.breakStartTime());
        LocalDateTime breakEnd = day.breakEndTime() == null ? null : date.atTime(day.breakEndTime());
        return !overlapsBreak(startLdt, endLdt, breakStart, breakEnd);
    }

    private static boolean overlapsBreak(
            LocalDateTime slotStart,
            LocalDateTime slotEnd,
            LocalDateTime breakStart,
            LocalDateTime breakEnd
    ) {
        if (breakStart == null || breakEnd == null) {
            return false;
        }
        return slotStart.isBefore(breakEnd) && slotEnd.isAfter(breakStart);
    }

    private static boolean isBarberBusy(
            UUID barberId,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            List<OccupiedInterval> confirmedAppointments,
            List<OccupiedInterval> timeBlocks
    ) {
        for (OccupiedInterval appointment : confirmedAppointments) {
            if (barberId.equals(appointment.barberId())
                    && intervalsOverlap(startsAt, endsAt, appointment.startsAt(), appointment.endsAt())) {
                return true;
            }
        }
        for (OccupiedInterval block : timeBlocks) {
            if ((block.barberId() == null || barberId.equals(block.barberId()))
                    && intervalsOverlap(startsAt, endsAt, block.startsAt(), block.endsAt())) {
                return true;
            }
        }
        return false;
    }

    private static boolean intervalsOverlap(
            OffsetDateTime aStart,
            OffsetDateTime aEnd,
            OffsetDateTime bStart,
            OffsetDateTime bEnd
    ) {
        return aStart.isBefore(bEnd) && aEnd.isAfter(bStart);
    }

    private void dispatchBookingConfirmedNotifications(
            ShopSchedulingConfig shop,
            AppointmentRecord appointment,
            String rawManagementToken,
            boolean includeManagementLink
    ) {
        ZonedDateTime localStart = appointment.startsAt().atZoneSameInstant(businessClock.getZone());
        String formattedDate = localStart.toLocalDate().format(DATE_BR_FORMATTER);
        String formattedTime = localStart.toLocalTime().format(TIME_FORMATTER);
        ZonedDateTime deadline = localStart.minusHours(shop.cancellationDeadlineHours());
        String managementUrl = notificationProperties.normalizedPublicBaseUrl()
                + "/b/" + shop.slug() + "?agendamento=" + rawManagementToken;

        String subject = "Agendamento confirmado (%s) — %s".formatted(appointment.bookingCode(), shop.name());
        StringBuilder emailBody = new StringBuilder();
        emailBody.append("Olá, ").append(appointment.customerName()).append("!\n\n");
        emailBody.append("Seu agendamento em ").append(shop.name()).append(" está confirmado.\n");
        emailBody.append("Código: ").append(appointment.bookingCode()).append("\n");
        emailBody.append("Serviço: ").append(appointment.serviceNameSnapshot()).append("\n");
        emailBody.append("Profissional: ").append(appointment.barberNameSnapshot()).append("\n");
        emailBody.append("Data e horário: ").append(formattedDate).append(" às ").append(formattedTime).append("\n");
        emailBody.append("Cancelamento gratuito até: ")
                .append(deadline.format(DATE_TIME_BR_FORMATTER))
                .append(" (").append(shop.cancellationDeadlineHours()).append("h antes)\n");
        if (includeManagementLink) {
            emailBody.append("\nGerenciar ou cancelar agendamento: ").append(managementUrl).append("\n");
        }

        notificationDispatchPort.sendEmail(
                shop.id(),
                appointment.id(),
                "BOOKING_CONFIRMED",
                appointment.customerName(),
                appointment.customerEmail(),
                subject,
                emailBody.toString()
        );

        String whatsappBody = includeManagementLink
                ? "Olá %s! Agendamento confirmado em %s (%s): %s com %s no dia %s às %s. Gerencie em: %s"
                        .formatted(
                                appointment.customerName(),
                                shop.name(),
                                appointment.bookingCode(),
                                appointment.serviceNameSnapshot(),
                                appointment.barberNameSnapshot(),
                                formattedDate,
                                formattedTime,
                                managementUrl
                        )
                : "Olá %s! Agendamento confirmado em %s (%s): %s com %s no dia %s às %s."
                        .formatted(
                                appointment.customerName(),
                                shop.name(),
                                appointment.bookingCode(),
                                appointment.serviceNameSnapshot(),
                                appointment.barberNameSnapshot(),
                                formattedDate,
                                formattedTime
                        );

        notificationDispatchPort.sendWhatsApp(
                shop.id(),
                appointment.id(),
                "BOOKING_CONFIRMED",
                appointment.customerName(),
                appointment.customerPhone(),
                whatsappBody
        );
    }

    private void dispatchBookingCancelledNotifications(
            ShopSchedulingConfig shop,
            AppointmentRecord appointment,
            String cancelledBy
    ) {
        ZonedDateTime localStart = appointment.startsAt().atZoneSameInstant(businessClock.getZone());
        String formattedDate = localStart.toLocalDate().format(DATE_BR_FORMATTER);
        String formattedTime = localStart.toLocalTime().format(TIME_FORMATTER);
        String originLabel = "customer".equals(cancelledBy)
                ? "pelo cliente"
                : "pela equipe da barbearia";

        String subject = "Agendamento cancelado (%s) — %s".formatted(appointment.bookingCode(), shop.name());
        StringBuilder emailBody = new StringBuilder();
        emailBody.append("Olá, ").append(appointment.customerName()).append(".\n\n");
        emailBody.append("O agendamento ").append(appointment.bookingCode())
                .append(" em ").append(shop.name()).append(" foi cancelado ").append(originLabel).append(".\n");
        emailBody.append("Serviço: ").append(appointment.serviceNameSnapshot()).append("\n");
        emailBody.append("Profissional: ").append(appointment.barberNameSnapshot()).append("\n");
        emailBody.append("Horário original: ").append(formattedDate).append(" às ").append(formattedTime).append("\n");
        if (appointment.cancellationReason() != null && !appointment.cancellationReason().isBlank()) {
            emailBody.append("Motivo: ").append(appointment.cancellationReason()).append("\n");
        }

        notificationDispatchPort.sendEmail(
                shop.id(),
                appointment.id(),
                "BOOKING_CANCELLED",
                appointment.customerName(),
                appointment.customerEmail(),
                subject,
                emailBody.toString()
        );

        String whatsappBody = "Olá %s, o agendamento %s em %s (%s às %s) foi cancelado %s."
                .formatted(
                        appointment.customerName(),
                        appointment.bookingCode(),
                        shop.name(),
                        formattedDate,
                        formattedTime,
                        originLabel
                );

        notificationDispatchPort.sendWhatsApp(
                shop.id(),
                appointment.id(),
                "BOOKING_CANCELLED",
                appointment.customerName(),
                appointment.customerPhone(),
                whatsappBody
        );
    }

    private PublicAppointmentResponse toPublicResponse(
            ShopSchedulingConfig shop,
            AppointmentRecord record,
            String rawManagementToken,
            boolean includeTokenInResponse
    ) {
        ZoneId zone = businessClock.getZone();
        ZonedDateTime zonedStart = record.startsAt().atZoneSameInstant(zone);
        ZonedDateTime zonedEnd = record.endsAt().atZoneSameInstant(zone);
        OffsetDateTime startsAt = zonedStart.toOffsetDateTime();
        OffsetDateTime endsAt = zonedEnd.toOffsetDateTime();
        OffsetDateTime deadlineAt = startsAt.minusHours(shop.cancellationDeadlineHours());
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        boolean canCancel = "confirmed".equals(record.status()) && !now.isAfter(deadlineAt);

        String exposedToken = includeTokenInResponse ? rawManagementToken : null;
        String managementPath = exposedToken != null
                ? "/b/" + shop.slug() + "?agendamento=" + exposedToken
                : "/b/" + shop.slug();

        return new PublicAppointmentResponse(
                record.id().toString(),
                record.bookingCode(),
                exposedToken,
                managementPath,
                record.status(),
                startsAt,
                endsAt,
                zonedStart.toLocalDate(),
                zonedStart.toLocalTime().format(TIME_FORMATTER),
                record.serviceId().toString(),
                record.serviceNameSnapshot(),
                record.serviceDurationMinutesSnapshot(),
                record.servicePriceMinorSnapshot(),
                record.barberId().toString(),
                record.barberNameSnapshot(),
                record.customerName(),
                record.customerPhone(),
                record.customerEmail(),
                record.notes(),
                canCancel,
                deadlineAt,
                shop.cancellationDeadlineHours(),
                toZoneOffset(record.cancelledAt(), zone),
                record.cancelledBy(),
                record.cancellationReason()
        );
    }

    private StaffAppointmentResponse toStaffResponse(AppointmentRecord record) {
        ZoneId zone = businessClock.getZone();
        ZonedDateTime zonedStart = record.startsAt().atZoneSameInstant(zone);
        ZonedDateTime zonedEnd = record.endsAt().atZoneSameInstant(zone);

        return new StaffAppointmentResponse(
                record.id().toString(),
                record.bookingCode(),
                record.status(),
                record.source(),
                zonedStart.toOffsetDateTime(),
                zonedEnd.toOffsetDateTime(),
                zonedStart.toLocalDate(),
                zonedStart.toLocalTime().format(TIME_FORMATTER),
                record.serviceId().toString(),
                record.serviceNameSnapshot(),
                record.serviceDurationMinutesSnapshot(),
                record.servicePriceMinorSnapshot(),
                record.barberId().toString(),
                record.barberNameSnapshot(),
                record.customerName(),
                record.customerPhone(),
                record.customerEmail(),
                record.notes(),
                toZoneOffset(record.cancelledAt(), zone),
                record.cancelledBy(),
                record.cancellationReason(),
                toZoneOffset(record.createdAt(), zone)
        );
    }

    private TimeBlockResponse withBlockZone(TimeBlockResponse block) {
        ZoneId zone = businessClock.getZone();
        return new TimeBlockResponse(
                block.id(),
                block.barberId(),
                block.barberName(),
                toZoneOffset(block.startsAt(), zone),
                toZoneOffset(block.endsAt(), zone),
                block.reason(),
                toZoneOffset(block.createdAt(), zone)
        );
    }

    private ParsedTimeRange parseBlockRange(CreateTimeBlockRequest request) {
        ZoneId zone = businessClock.getZone();
        if (request.startsAt() != null && !request.startsAt().isBlank()
                && request.endsAt() != null && !request.endsAt().isBlank()) {
            return new ParsedTimeRange(
                    parseFlexibleDateTime(request.startsAt(), zone),
                    parseFlexibleDateTime(request.endsAt(), zone)
            );
        }
        if (request.date() != null && !request.date().isBlank()
                && request.startTime() != null && !request.startTime().isBlank()
                && request.endTime() != null && !request.endTime().isBlank()) {
            LocalDate date = parseRequiredDate(request.date(), "INVALID_TIME_BLOCK_RANGE", "Data do bloqueio inválida.");
            LocalTime startTime = parseRequiredTime(request.startTime());
            LocalTime endTime = parseRequiredTime(request.endTime());
            return new ParsedTimeRange(
                    date.atTime(startTime).atZone(zone).toOffsetDateTime(),
                    date.atTime(endTime).atZone(zone).toOffsetDateTime()
            );
        }
        throw new ApiException(
                HttpStatus.BAD_REQUEST,
                "INVALID_TIME_BLOCK_RANGE",
                "Informe o início e o término do bloqueio."
        );
    }

    private static OffsetDateTime parseFlexibleDateTime(String rawValue, ZoneId zone) {
        String trimmed = rawValue.trim();
        try {
            return OffsetDateTime.parse(trimmed).atZoneSameInstant(zone).toOffsetDateTime();
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(trimmed).atZone(zone).toOffsetDateTime();
            } catch (DateTimeParseException exception) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_TIME_BLOCK_RANGE",
                        "Formato de data e hora inválido para o bloqueio."
                );
            }
        }
    }

    private static OffsetDateTime toZoneOffset(OffsetDateTime timestamp, ZoneId zone) {
        return timestamp == null ? null : timestamp.atZoneSameInstant(zone).toOffsetDateTime();
    }

    private static UUID resolveEffectiveBarberFilter(BarbershopAccess access, UUID requestedBarberId) {
        if (!access.isBarber()) {
            return requestedBarberId;
        }
        UUID ownBarberId = requireOwnBarberId(access);
        if (requestedBarberId != null && !requestedBarberId.equals(ownBarberId)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Você só pode consultar os registros da sua própria agenda."
            );
        }
        return ownBarberId;
    }

    private static UUID requireOwnBarberId(BarbershopAccess access) {
        if (access.barberId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Sua conta de barbeiro não possui profissional vinculado."
            );
        }
        return access.barberId();
    }

    private static String normalizeOptionalStatusFilter(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank() || "all".equalsIgnoreCase(rawStatus.trim())) {
            return null;
        }
        String normalized = rawStatus.trim().toLowerCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(normalized)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_APPOINTMENT_STATUS",
                    "Filtro de status inválido."
            );
        }
        return normalized;
    }

    private static void validateDateRange(LocalDate from, LocalDate to, int maxDaysInclusive) {
        if (to.isBefore(from)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "A data final deve ser igual ou posterior à data inicial."
            );
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > maxDaysInclusive) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_RANGE",
                    "O intervalo consultado pode ter no máximo %d dias.".formatted(maxDaysInclusive)
            );
        }
    }

    private static LookupCriteria parseLookupCriteria(String rawToken, String rawCode, String rawEmail) {
        if (rawToken != null && !rawToken.isBlank()) {
            return new LookupCriteria(rawToken.trim(), null, null);
        }
        if (rawCode != null && !rawCode.isBlank() && rawEmail != null && !rawEmail.isBlank()) {
            return new LookupCriteria(
                    null,
                    rawCode.trim().toUpperCase(Locale.ROOT),
                    rawEmail.trim().toLowerCase(Locale.ROOT)
            );
        }
        throw invalidLookup();
    }

    private static UUID parseRequiredUuid(String raw, String code, String message) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
    }

    private static UUID parseOptionalUuid(String raw, String code, String message) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
    }

    private static LocalDate parseRequiredDate(String raw, String code, String message) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, message);
        }
    }

    private static LocalTime parseRequiredTime(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME", "Informe o horário no formato HH:mm.");
        }
        String trimmed = raw.trim();
        if (!TIME_PATTERN.matcher(trimmed).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIME", "Informe o horário no formato HH:mm.");
        }
        return LocalTime.parse(trimmed, TIME_FORMATTER);
    }

    private static String normalizeCustomerName(String rawName) {
        return normalizeRequiredText(
                rawName,
                2,
                140,
                "INVALID_CUSTOMER_NAME",
                "Informe o nome completo (entre 2 e 140 caracteres)."
        );
    }

    private static String normalizeCustomerEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CUSTOMER_EMAIL", "Informe um e-mail válido.");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 320 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CUSTOMER_EMAIL", "Informe um e-mail válido.");
        }
        return normalized;
    }

    private static String normalizeRequiredText(String raw, int min, int max, String code, String message) {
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

    private static boolean isOverlapOrDeadlockViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && ("23P01".equals(sqlException.getSQLState())
                            || "40P01".equals(sqlException.getSQLState()))) {
                return true;
            }
            String message = current.getMessage();
            if (message != null
                    && (message.contains("appointments_no_overlap_per_barber")
                            || message.contains("exclusion constraint"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean isOverlapConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && "23P01".equals(sqlException.getSQLState())) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.contains("appointments_no_overlap_per_barber")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean isBookingCodeCollision(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains("appointments_shop_code_unique")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static ApiException barbershopNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "BARBERSHOP_NOT_FOUND", "Barbearia não encontrada.");
    }

    private static ApiException serviceNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND", "Serviço não encontrado.");
    }

    private static ApiException barberNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "BARBER_NOT_FOUND", "Profissional não encontrado.");
    }

    private static ApiException appointmentNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "APPOINTMENT_NOT_FOUND", "Agendamento não encontrado.");
    }

    private static ApiException invalidLookup() {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "INVALID_LOOKUP",
                "Informe o token de gerenciamento ou o código do agendamento junto com o e-mail."
        );
    }

    private static ApiException timeSlotUnavailable() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "TIME_SLOT_UNAVAILABLE",
                "Este horário acabou de ser reservado. Escolha outro horário disponível."
        );
    }

    private record SlotBucket(
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            String time,
            List<String> barberIds
    ) {
    }

    private record CreatedAppointmentResult(
            AppointmentRecord appointment,
            String rawManagementToken
    ) {
    }

    private record LookupCriteria(
            String token,
            String bookingCode,
            String email
    ) {
        boolean isByToken() {
            return token != null;
        }
    }

    private record ParsedTimeRange(
            OffsetDateTime startsAt,
            OffsetDateTime endsAt
    ) {
    }
}

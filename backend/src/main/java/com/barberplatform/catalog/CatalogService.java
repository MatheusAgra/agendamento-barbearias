package com.barberplatform.catalog;

import com.barberplatform.barbershops.BarbershopAccess;
import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.barbershops.BarbershopService;
import com.barberplatform.catalog.api.BarberItemResponse;
import com.barberplatform.catalog.api.BarberListResponse;
import com.barberplatform.catalog.api.BarberUpsertRequest;
import com.barberplatform.catalog.api.BarbershopHoursResponse;
import com.barberplatform.catalog.api.BarbershopHoursUpdateRequest;
import com.barberplatform.catalog.api.BusinessHourDayDto;
import com.barberplatform.catalog.api.ServiceItemResponse;
import com.barberplatform.catalog.api.ServiceListResponse;
import com.barberplatform.catalog.api.ServiceUpsertRequest;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class CatalogService {

    private static final long MAX_PRICE_MINOR = 10_000_000L;

    private final CatalogRepository catalogRepository;
    private final BarbershopAccessResolver accessResolver;
    private final Clock businessClock;

    public CatalogService(
            CatalogRepository catalogRepository,
            BarbershopAccessResolver accessResolver,
            Clock businessClock
    ) {
        this.catalogRepository = catalogRepository;
        this.accessResolver = accessResolver;
        this.businessClock = businessClock;
    }

    @Transactional(readOnly = true)
    public ServiceListResponse listServices(AccountPrincipal principal) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        return new ServiceListResponse(catalogRepository.findServicesByBarbershop(access.barbershopId(), false));
    }

    @Transactional
    public ServiceItemResponse createService(AccountPrincipal principal, ServiceUpsertRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        ValidatedServiceData data = validateService(request);

        UUID serviceId = UUID.randomUUID();
        int displayOrder = catalogRepository.nextServiceDisplayOrder(access.barbershopId());
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.insertService(
                serviceId,
                access.barbershopId(),
                data.name(),
                data.description(),
                data.durationMinutes(),
                data.priceMinor(),
                data.active(),
                displayOrder,
                now
        );

        return new ServiceItemResponse(
                serviceId.toString(),
                data.name(),
                data.description(),
                data.durationMinutes(),
                data.priceMinor(),
                data.active(),
                displayOrder
        );
    }

    @Transactional
    public ServiceItemResponse updateService(AccountPrincipal principal, UUID serviceId, ServiceUpsertRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        ServiceItemResponse existing = catalogRepository.findServiceByIdAndBarbershopId(access.barbershopId(), serviceId)
                .orElseThrow(CatalogService::serviceNotFound);

        ValidatedServiceData data = validateService(request);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.updateService(
                serviceId,
                access.barbershopId(),
                data.name(),
                data.description(),
                data.durationMinutes(),
                data.priceMinor(),
                data.active(),
                now
        );

        return new ServiceItemResponse(
                existing.id(),
                data.name(),
                data.description(),
                data.durationMinutes(),
                data.priceMinor(),
                data.active(),
                existing.displayOrder()
        );
    }

    @Transactional
    public void deleteService(AccountPrincipal principal, UUID serviceId) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        if (catalogRepository.findServiceByIdAndBarbershopId(access.barbershopId(), serviceId).isEmpty()) {
            throw serviceNotFound();
        }
        if (catalogRepository.hasAppointmentsForService(access.barbershopId(), serviceId)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "SERVICE_HAS_APPOINTMENTS",
                    "Este serviço possui agendamentos registrados. Desative o serviço em vez de excluí-lo."
            );
        }
        int deleted = catalogRepository.deleteService(access.barbershopId(), serviceId);
        if (deleted == 0) {
            throw serviceNotFound();
        }
    }

    @Transactional(readOnly = true)
    public BarberListResponse listBarbers(AccountPrincipal principal) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        List<CatalogRepository.BarberRecord> barbers = catalogRepository.findBarbersByBarbershop(access.barbershopId(), false);
        Map<UUID, List<String>> servicesByBarber = catalogRepository.findBarberServiceIdsByBarbershop(access.barbershopId(), false);
        Map<UUID, List<BusinessHourDayDto>> hoursByBarber = catalogRepository.findBarberHoursByBarbershop(access.barbershopId());

        List<BarberItemResponse> items = barbers.stream()
                .map(barber -> new BarberItemResponse(
                        barber.id().toString(),
                        barber.name(),
                        barber.roleTitle(),
                        barber.bio(),
                        access.isManagerOrOwner() ? barber.phone() : null,
                        barber.active(),
                        barber.allServices(),
                        barber.allServices()
                                ? List.of()
                                : List.copyOf(servicesByBarber.getOrDefault(barber.id(), List.of())),
                        barber.usesBarbershopHours(),
                        barber.usesBarbershopHours()
                                ? List.of()
                                : List.copyOf(hoursByBarber.getOrDefault(barber.id(), List.of())),
                        barber.displayOrder(),
                        barber.avatarUrl()
                ))
                .toList();

        return new BarberListResponse(items);
    }

    @Transactional
    public BarberItemResponse createBarber(AccountPrincipal principal, BarberUpsertRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        ValidatedBarberData data = validateBarber(access.barbershopId(), request);

        UUID barberId = UUID.randomUUID();
        int displayOrder = catalogRepository.nextBarberDisplayOrder(access.barbershopId());
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.insertBarber(
                barberId,
                access.barbershopId(),
                data.name(),
                data.roleTitle(),
                data.bio(),
                data.phone(),
                data.active(),
                data.allServices(),
                data.usesBarbershopHours(),
                displayOrder,
                now
        );

        catalogRepository.replaceBarberServices(access.barbershopId(), barberId, data.serviceIds());
        catalogRepository.replaceBarberHours(access.barbershopId(), barberId, data.businessHours());

        List<String> persistedServiceIds = data.allServices()
                ? List.of()
                : catalogRepository.findBarberServiceIdsForBarber(access.barbershopId(), barberId);
        List<BusinessHourDayDto> persistedHours = data.usesBarbershopHours()
                ? List.of()
                : BusinessHoursValidator.toDtos(data.businessHours());

        return new BarberItemResponse(
                barberId.toString(),
                data.name(),
                data.roleTitle(),
                data.bio(),
                data.phone(),
                data.active(),
                data.allServices(),
                persistedServiceIds,
                data.usesBarbershopHours(),
                persistedHours,
                displayOrder,
                null
        );
    }

    @Transactional
    public BarberItemResponse updateBarber(AccountPrincipal principal, UUID barberId, BarberUpsertRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        CatalogRepository.BarberRecord existing = catalogRepository.findBarberByIdAndBarbershopId(access.barbershopId(), barberId)
                .orElseThrow(CatalogService::barberNotFound);

        ValidatedBarberData data = validateBarber(access.barbershopId(), request);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.updateBarber(
                barberId,
                access.barbershopId(),
                data.name(),
                data.roleTitle(),
                data.bio(),
                data.phone(),
                data.active(),
                data.allServices(),
                data.usesBarbershopHours(),
                now
        );

        catalogRepository.replaceBarberServices(access.barbershopId(), barberId, data.serviceIds());
        catalogRepository.replaceBarberHours(access.barbershopId(), barberId, data.businessHours());

        List<String> persistedServiceIds = data.allServices()
                ? List.of()
                : catalogRepository.findBarberServiceIdsForBarber(access.barbershopId(), barberId);
        List<BusinessHourDayDto> persistedHours = data.usesBarbershopHours()
                ? List.of()
                : BusinessHoursValidator.toDtos(data.businessHours());

        return new BarberItemResponse(
                existing.id().toString(),
                data.name(),
                data.roleTitle(),
                data.bio(),
                data.phone(),
                data.active(),
                data.allServices(),
                persistedServiceIds,
                data.usesBarbershopHours(),
                persistedHours,
                existing.displayOrder(),
                existing.avatarUrl()
        );
    }

    @Transactional
    public void deleteBarber(AccountPrincipal principal, UUID barberId) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        if (catalogRepository.findBarberByIdAndBarbershopId(access.barbershopId(), barberId).isEmpty()) {
            throw barberNotFound();
        }
        if (catalogRepository.hasAppointmentsForBarber(access.barbershopId(), barberId)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BARBER_HAS_APPOINTMENTS",
                    "Este barbeiro possui agendamentos registrados. Desative o cadastro em vez de excluí-lo."
            );
        }
        int deleted = catalogRepository.deleteBarber(access.barbershopId(), barberId);
        if (deleted == 0) {
            throw barberNotFound();
        }
    }

    @Transactional(readOnly = true)
    public BarbershopHoursResponse getHours(AccountPrincipal principal) {
        BarbershopAccess access = accessResolver.resolveForRead(principal);
        List<BusinessHourDayDto> saved = catalogRepository.findBarbershopHours(access.barbershopId());
        if (saved.isEmpty()) {
            return new BarbershopHoursResponse(false, BusinessHoursValidator.defaultSuggestion());
        }
        return new BarbershopHoursResponse(true, saved);
    }

    @Transactional
    public BarbershopHoursResponse updateHours(AccountPrincipal principal, BarbershopHoursUpdateRequest request) {
        BarbershopAccess access = accessResolver.resolveForManagementWrite(principal);
        List<BusinessHoursValidator.ValidatedBusinessHourDay> validated = BusinessHoursValidator.validate(
                request == null ? null : request.days()
        );
        catalogRepository.replaceBarbershopHours(access.barbershopId(), validated);
        return new BarbershopHoursResponse(true, BusinessHoursValidator.toDtos(validated));
    }

    private ValidatedServiceData validateService(ServiceUpsertRequest request) {
        if (request == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SERVICE_NAME",
                    "O nome do serviço deve ter entre 2 e 120 caracteres."
            );
        }

        String name = normalizeRequiredText(
                request.name(),
                2,
                120,
                "INVALID_SERVICE_NAME",
                "O nome do serviço deve ter entre 2 e 120 caracteres."
        );
        String description = normalizeOptionalText(
                request.description(),
                300,
                "INVALID_SERVICE_DESCRIPTION",
                "A descrição do serviço deve ter no máximo 300 caracteres."
        );
        if (request.durationMinutes() == null
                || request.durationMinutes() < 5
                || request.durationMinutes() > 480) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SERVICE_DURATION",
                    "A duração do serviço deve ficar entre 5 e 480 minutos."
            );
        }
        if (request.priceMinor() == null
                || request.priceMinor() <= 0
                || request.priceMinor() > MAX_PRICE_MINOR) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_SERVICE_PRICE",
                    "O preço do serviço deve ser maior que zero e até R$ 100.000,00."
            );
        }
        boolean active = request.active() == null || request.active();

        return new ValidatedServiceData(
                name,
                description,
                request.durationMinutes(),
                request.priceMinor(),
                active
        );
    }

    private ValidatedBarberData validateBarber(UUID barbershopId, BarberUpsertRequest request) {
        if (request == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BARBER_NAME",
                    "O nome do barbeiro deve ter entre 2 e 120 caracteres."
            );
        }

        String name = normalizeRequiredText(
                request.name(),
                2,
                120,
                "INVALID_BARBER_NAME",
                "O nome do barbeiro deve ter entre 2 e 120 caracteres."
        );
        String roleTitle = normalizeOptionalText(
                request.roleTitle(),
                80,
                "INVALID_BARBER_ROLE_TITLE",
                "A função do barbeiro deve ter no máximo 80 caracteres."
        );
        String bio = normalizeOptionalText(
                request.bio(),
                280,
                "INVALID_BARBER_BIO",
                "A apresentação do barbeiro deve ter no máximo 280 caracteres."
        );
        String phone = request.phone() == null || request.phone().isBlank()
                ? null
                : BarbershopService.normalizePhone(request.phone());
        boolean active = request.active() == null || request.active();
        boolean allServices = request.allServices() == null || request.allServices();
        boolean usesBarbershopHours = request.usesBarbershopHours() == null || request.usesBarbershopHours();

        List<UUID> serviceIds = allServices
                ? List.of()
                : validateSelectedServices(barbershopId, request.serviceIds());

        List<BusinessHoursValidator.ValidatedBusinessHourDay> businessHours = usesBarbershopHours
                ? List.of()
                : BusinessHoursValidator.validate(request.businessHours());

        return new ValidatedBarberData(
                name,
                roleTitle,
                bio,
                phone,
                active,
                allServices,
                serviceIds,
                usesBarbershopHours,
                businessHours
        );
    }

    private List<UUID> validateSelectedServices(UUID barbershopId, List<String> rawServiceIds) {
        if (rawServiceIds == null || rawServiceIds.isEmpty()) {
            return List.of();
        }

        Set<UUID> uniqueIds = new LinkedHashSet<>();
        for (String rawId : rawServiceIds) {
            if (rawId == null || rawId.isBlank()) {
                throw invalidServiceSelection("Identificador de serviço inválido na seleção.");
            }
            UUID parsed;
            try {
                parsed = UUID.fromString(rawId.trim());
            } catch (IllegalArgumentException exception) {
                throw invalidServiceSelection("Identificador de serviço inválido na seleção.");
            }
            if (!uniqueIds.add(parsed)) {
                throw invalidServiceSelection("Não repita o mesmo serviço na seleção do barbeiro.");
            }
        }

        Set<UUID> existingOwnedIds = catalogRepository.findExistingServiceIdsForBarbershop(barbershopId, uniqueIds);
        if (existingOwnedIds.size() != uniqueIds.size()) {
            throw invalidServiceSelection("Um ou mais serviços selecionados não pertencem a esta barbearia.");
        }

        return new ArrayList<>(uniqueIds);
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

    private static ApiException invalidServiceSelection(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SERVICE_SELECTION", message);
    }

    private static ApiException serviceNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND", "Serviço não encontrado.");
    }

    private static ApiException barberNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "BARBER_NOT_FOUND", "Barbeiro não encontrado.");
    }

    private record ValidatedServiceData(
            String name,
            String description,
            int durationMinutes,
            long priceMinor,
            boolean active
    ) {
    }

    private record ValidatedBarberData(
            String name,
            String roleTitle,
            String bio,
            String phone,
            boolean active,
            boolean allServices,
            List<UUID> serviceIds,
            boolean usesBarbershopHours,
            List<BusinessHoursValidator.ValidatedBusinessHourDay> businessHours
    ) {
    }
}

package com.barberplatform.catalog;

import com.barberplatform.barbershops.BarbershopService;
import com.barberplatform.billing.BillingService;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.catalog.api.BarberItemResponse;
import com.barberplatform.catalog.api.BarberListResponse;
import com.barberplatform.catalog.api.BarberUpsertRequest;
import com.barberplatform.catalog.api.BarbershopHoursResponse;
import com.barberplatform.catalog.api.BarbershopHoursUpdateRequest;
import com.barberplatform.catalog.api.BusinessHourDayDto;
import com.barberplatform.catalog.api.ServiceItemResponse;
import com.barberplatform.catalog.api.ServiceListResponse;
import com.barberplatform.catalog.api.ServiceUpsertRequest;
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
    private final BillingService billingService;
    private final Clock businessClock;

    public CatalogService(
            CatalogRepository catalogRepository,
            BillingService billingService,
            Clock businessClock
    ) {
        this.catalogRepository = catalogRepository;
        this.billingService = billingService;
        this.businessClock = businessClock;
    }

    @Transactional(readOnly = true)
    public ServiceListResponse listServices(UUID ownerUserId) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForRead(ownerUserId);
        return new ServiceListResponse(catalogRepository.findServicesByBarbershop(shop.id(), false));
    }

    @Transactional
    public ServiceItemResponse createService(UUID ownerUserId, ServiceUpsertRequest request) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        ValidatedServiceData data = validateService(request);

        UUID serviceId = UUID.randomUUID();
        int displayOrder = catalogRepository.nextServiceDisplayOrder(shop.id());
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.insertService(
                serviceId,
                shop.id(),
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
    public ServiceItemResponse updateService(UUID ownerUserId, UUID serviceId, ServiceUpsertRequest request) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        ServiceItemResponse existing = catalogRepository.findServiceByIdAndBarbershopId(shop.id(), serviceId)
                .orElseThrow(CatalogService::serviceNotFound);

        ValidatedServiceData data = validateService(request);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.updateService(
                serviceId,
                shop.id(),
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
    public void deleteService(UUID ownerUserId, UUID serviceId) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        int deleted = catalogRepository.deleteService(shop.id(), serviceId);
        if (deleted == 0) {
            throw serviceNotFound();
        }
    }

    @Transactional(readOnly = true)
    public BarberListResponse listBarbers(UUID ownerUserId) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForRead(ownerUserId);
        List<CatalogRepository.BarberRecord> barbers = catalogRepository.findBarbersByBarbershop(shop.id(), false);
        Map<UUID, List<String>> servicesByBarber = catalogRepository.findBarberServiceIdsByBarbershop(shop.id(), false);
        Map<UUID, List<BusinessHourDayDto>> hoursByBarber = catalogRepository.findBarberHoursByBarbershop(shop.id());

        List<BarberItemResponse> items = barbers.stream()
                .map(barber -> new BarberItemResponse(
                        barber.id().toString(),
                        barber.name(),
                        barber.roleTitle(),
                        barber.bio(),
                        barber.phone(),
                        barber.active(),
                        barber.allServices(),
                        barber.allServices()
                                ? List.of()
                                : List.copyOf(servicesByBarber.getOrDefault(barber.id(), List.of())),
                        barber.usesBarbershopHours(),
                        barber.usesBarbershopHours()
                                ? List.of()
                                : List.copyOf(hoursByBarber.getOrDefault(barber.id(), List.of())),
                        barber.displayOrder()
                ))
                .toList();

        return new BarberListResponse(items);
    }

    @Transactional
    public BarberItemResponse createBarber(UUID ownerUserId, BarberUpsertRequest request) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        ValidatedBarberData data = validateBarber(shop.id(), request);

        UUID barberId = UUID.randomUUID();
        int displayOrder = catalogRepository.nextBarberDisplayOrder(shop.id());
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.insertBarber(
                barberId,
                shop.id(),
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

        catalogRepository.replaceBarberServices(shop.id(), barberId, data.serviceIds());
        catalogRepository.replaceBarberHours(shop.id(), barberId, data.businessHours());

        List<String> persistedServiceIds = data.allServices()
                ? List.of()
                : catalogRepository.findBarberServiceIdsForBarber(shop.id(), barberId);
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
                displayOrder
        );
    }

    @Transactional
    public BarberItemResponse updateBarber(UUID ownerUserId, UUID barberId, BarberUpsertRequest request) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        CatalogRepository.BarberRecord existing = catalogRepository.findBarberByIdAndBarbershopId(shop.id(), barberId)
                .orElseThrow(CatalogService::barberNotFound);

        ValidatedBarberData data = validateBarber(shop.id(), request);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        catalogRepository.updateBarber(
                barberId,
                shop.id(),
                data.name(),
                data.roleTitle(),
                data.bio(),
                data.phone(),
                data.active(),
                data.allServices(),
                data.usesBarbershopHours(),
                now
        );

        catalogRepository.replaceBarberServices(shop.id(), barberId, data.serviceIds());
        catalogRepository.replaceBarberHours(shop.id(), barberId, data.businessHours());

        List<String> persistedServiceIds = data.allServices()
                ? List.of()
                : catalogRepository.findBarberServiceIdsForBarber(shop.id(), barberId);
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
                existing.displayOrder()
        );
    }

    @Transactional
    public void deleteBarber(UUID ownerUserId, UUID barberId) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        int deleted = catalogRepository.deleteBarber(shop.id(), barberId);
        if (deleted == 0) {
            throw barberNotFound();
        }
    }

    @Transactional(readOnly = true)
    public BarbershopHoursResponse getHours(UUID ownerUserId) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForRead(ownerUserId);
        List<BusinessHourDayDto> saved = catalogRepository.findBarbershopHours(shop.id());
        if (saved.isEmpty()) {
            return new BarbershopHoursResponse(false, BusinessHoursValidator.defaultSuggestion());
        }
        return new BarbershopHoursResponse(true, saved);
    }

    @Transactional
    public BarbershopHoursResponse updateHours(UUID ownerUserId, BarbershopHoursUpdateRequest request) {
        CatalogRepository.OwnerBarbershopRecord shop = requireOwnerBarbershopForWrite(ownerUserId);
        List<BusinessHoursValidator.ValidatedBusinessHourDay> validated = BusinessHoursValidator.validate(
                request == null ? null : request.days()
        );
        catalogRepository.replaceBarbershopHours(shop.id(), validated);
        return new BarbershopHoursResponse(true, BusinessHoursValidator.toDtos(validated));
    }

    private CatalogRepository.OwnerBarbershopRecord requireOwnerBarbershopForRead(UUID ownerUserId) {
        return catalogRepository.findOwnerBarbershop(ownerUserId, false)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));
    }

    private CatalogRepository.OwnerBarbershopRecord requireOwnerBarbershopForWrite(UUID ownerUserId) {
        CatalogRepository.OwnerBarbershopRecord shop = catalogRepository.findOwnerBarbershop(ownerUserId, true)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia cadastrada para esta conta."
                ));

        if ("suspended".equals(shop.status())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "BARBERSHOP_SUSPENDED",
                    "Sua barbearia está suspensa pela plataforma. Entre em contato com o suporte para reativação."
            );
        }

        if (!"active".equals(shop.status())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "BARBERSHOP_INACTIVE",
                    "Sua barbearia não está ativa para alterações."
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

        return shop;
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

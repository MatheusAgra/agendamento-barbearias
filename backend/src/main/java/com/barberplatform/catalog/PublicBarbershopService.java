package com.barberplatform.catalog;

import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.catalog.api.BusinessHourDayDto;
import com.barberplatform.catalog.api.PublicBarbershopResponse;
import com.barberplatform.catalog.api.ServiceItemResponse;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PublicBarbershopService {

    private final CatalogRepository catalogRepository;
    private final BarbershopAccessResolver accessResolver;

    public PublicBarbershopService(
            CatalogRepository catalogRepository,
            BarbershopAccessResolver accessResolver
    ) {
        this.catalogRepository = catalogRepository;
        this.accessResolver = accessResolver;
    }

    @Transactional(readOnly = true)
    public PublicBarbershopResponse getPublicPage(String rawSlug) {
        String slug = rawSlug == null ? "" : rawSlug.trim();
        if (slug.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "BARBERSHOP_NOT_FOUND", "Barbearia não encontrada.");
        }

        CatalogRepository.PublicBarbershopRecord shop = catalogRepository.findPublicBarbershopBySlug(slug)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Barbearia não encontrada."
                ));

        if (!accessResolver.isOperationallyAvailableForPublic(shop.id(), shop.ownerUserId(), shop.status())) {
            throw unavailable();
        }

        List<BusinessHourDayDto> shopHours = catalogRepository.findBarbershopHours(shop.id());
        boolean hoursConfigured = !shopHours.isEmpty();

        List<PublicBarbershopResponse.PublicServiceItem> services = catalogRepository
                .findServicesByBarbershop(shop.id(), true)
                .stream()
                .map(PublicBarbershopService::toPublicService)
                .toList();

        List<CatalogRepository.BarberRecord> activeBarbers = catalogRepository.findBarbersByBarbershop(shop.id(), true);
        Map<UUID, List<String>> activeServicesByBarber = activeBarbers.isEmpty()
                ? Map.of()
                : catalogRepository.findBarberServiceIdsByBarbershop(shop.id(), true);
        Map<UUID, List<BusinessHourDayDto>> hoursByBarber = activeBarbers.isEmpty()
                ? Map.of()
                : catalogRepository.findBarberHoursByBarbershop(shop.id());

        List<PublicBarbershopResponse.PublicBarberItem> barbers = activeBarbers.stream()
                .map(barber -> new PublicBarbershopResponse.PublicBarberItem(
                        barber.id().toString(),
                        barber.name(),
                        barber.roleTitle(),
                        barber.bio(),
                        barber.avatarUrl(),
                        barber.allServices(),
                        barber.allServices()
                                ? List.of()
                                : List.copyOf(activeServicesByBarber.getOrDefault(barber.id(), List.of())),
                        barber.usesBarbershopHours(),
                        barber.usesBarbershopHours()
                                ? List.of()
                                : List.copyOf(hoursByBarber.getOrDefault(barber.id(), List.of()))
                ))
                .toList();

        return new PublicBarbershopResponse(
                shop.name(),
                shop.slug(),
                shop.description(),
                shop.addressLine(),
                shop.neighborhood(),
                shop.city(),
                shop.state(),
                shop.phone(),
                shop.instagramHandle(),
                shop.accentColor(),
                shop.logoUrl(),
                shop.bookingSlotIntervalMinutes(),
                shop.minBookingNoticeMinutes(),
                shop.maxBookingAdvanceDays(),
                shop.cancellationDeadlineHours(),
                hoursConfigured,
                hoursConfigured ? shopHours : List.of(),
                services,
                barbers
        );
    }

    private static PublicBarbershopResponse.PublicServiceItem toPublicService(ServiceItemResponse item) {
        return new PublicBarbershopResponse.PublicServiceItem(
                item.id(),
                item.name(),
                item.description(),
                item.durationMinutes(),
                item.priceMinor()
        );
    }

    private static ApiException unavailable() {
        return new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "BARBERSHOP_UNAVAILABLE",
                "Esta página está temporariamente indisponível."
        );
    }
}

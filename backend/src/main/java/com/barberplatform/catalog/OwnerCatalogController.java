package com.barberplatform.catalog;

import com.barberplatform.catalog.api.BarberItemResponse;
import com.barberplatform.catalog.api.BarberListResponse;
import com.barberplatform.catalog.api.BarberUpsertRequest;
import com.barberplatform.catalog.api.BarbershopHoursResponse;
import com.barberplatform.catalog.api.BarbershopHoursUpdateRequest;
import com.barberplatform.catalog.api.ServiceItemResponse;
import com.barberplatform.catalog.api.ServiceListResponse;
import com.barberplatform.catalog.api.ServiceUpsertRequest;
import com.barberplatform.identity.AccountPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/barbershop")
public class OwnerCatalogController {

    private final CatalogService catalogService;

    public OwnerCatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/services")
    public ServiceListResponse listServices(@AuthenticationPrincipal AccountPrincipal principal) {
        return catalogService.listServices(principal.id());
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceItemResponse createService(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) ServiceUpsertRequest request
    ) {
        return catalogService.createService(principal.id(), request);
    }

    @PutMapping("/services/{id}")
    public ServiceItemResponse updateService(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) ServiceUpsertRequest request
    ) {
        return catalogService.updateService(principal.id(), id, request);
    }

    @DeleteMapping("/services/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteService(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id
    ) {
        catalogService.deleteService(principal.id(), id);
    }

    @GetMapping("/barbers")
    public BarberListResponse listBarbers(@AuthenticationPrincipal AccountPrincipal principal) {
        return catalogService.listBarbers(principal.id());
    }

    @PostMapping("/barbers")
    @ResponseStatus(HttpStatus.CREATED)
    public BarberItemResponse createBarber(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) BarberUpsertRequest request
    ) {
        return catalogService.createBarber(principal.id(), request);
    }

    @PutMapping("/barbers/{id}")
    public BarberItemResponse updateBarber(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) BarberUpsertRequest request
    ) {
        return catalogService.updateBarber(principal.id(), id, request);
    }

    @DeleteMapping("/barbers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBarber(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id
    ) {
        catalogService.deleteBarber(principal.id(), id);
    }

    @GetMapping("/hours")
    public BarbershopHoursResponse getHours(@AuthenticationPrincipal AccountPrincipal principal) {
        return catalogService.getHours(principal.id());
    }

    @PutMapping("/hours")
    public BarbershopHoursResponse updateHours(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) BarbershopHoursUpdateRequest request
    ) {
        return catalogService.updateHours(principal.id(), request);
    }
}

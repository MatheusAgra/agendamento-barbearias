package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopResponse;
import com.barberplatform.barbershops.api.BarbershopUpsertRequest;
import com.barberplatform.identity.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/barbershop")
public class BarbershopController {

    private final BarbershopService barbershopService;

    public BarbershopController(BarbershopService barbershopService) {
        this.barbershopService = barbershopService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BarbershopResponse create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody BarbershopUpsertRequest request
    ) {
        return barbershopService.create(principal.id(), request);
    }

    @GetMapping
    public BarbershopResponse getMine(@AuthenticationPrincipal AccountPrincipal principal) {
        return barbershopService.getMine(principal.id());
    }

    @PutMapping
    public BarbershopResponse updateMine(
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody BarbershopUpsertRequest request
    ) {
        return barbershopService.updateMine(principal.id(), request);
    }
}

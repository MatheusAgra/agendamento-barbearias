package com.barberplatform.billing;

import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.billing.api.CheckoutRequest;
import com.barberplatform.billing.api.CheckoutResponse;
import com.barberplatform.identity.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private final BillingService billingService;
    private final BarbershopAccessResolver accessResolver;

    public BillingController(
            BillingService billingService,
            BarbershopAccessResolver accessResolver
    ) {
        this.billingService = billingService;
        this.accessResolver = accessResolver;
    }

    @GetMapping("/status")
    public BillingStatusResponse status(@AuthenticationPrincipal AccountPrincipal principal) {
        return accessResolver.getBillingStatusForStaff(principal);
    }

    @PostMapping("/checkout")
    public CheckoutResponse checkout(
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody CheckoutRequest request
    ) {
        return billingService.checkout(principal.id(), request.billingMethod());
    }

    @PostMapping("/subscription/cancel")
    public BillingStatusResponse cancelSubscription(@AuthenticationPrincipal AccountPrincipal principal) {
        return billingService.cancelSubscription(principal.id());
    }
}

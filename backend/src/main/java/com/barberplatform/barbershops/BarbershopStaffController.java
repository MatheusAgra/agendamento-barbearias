package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopStaffListResponse;
import com.barberplatform.barbershops.api.BarbershopStaffMemberResponse;
import com.barberplatform.barbershops.api.CreateBarbershopManagerRequest;
import com.barberplatform.barbershops.api.CreateBarbershopStaffResponse;
import com.barberplatform.barbershops.api.EnableBarberAccountRequest;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.api.ActionLinkResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/barbershop/staff")
public class BarbershopStaffController {

    private final BarbershopStaffService staffService;

    public BarbershopStaffController(BarbershopStaffService staffService) {
        this.staffService = staffService;
    }

    @GetMapping
    public BarbershopStaffListResponse list(@AuthenticationPrincipal AccountPrincipal principal) {
        return staffService.list(principal);
    }

    @PostMapping("/managers")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateBarbershopStaffResponse createManager(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody CreateBarbershopManagerRequest request
    ) {
        return staffService.createManager(principal, request);
    }

    @PostMapping("/barbers/{barberId}/account")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateBarbershopStaffResponse enableBarberAccount(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("barberId") UUID barberId,
            @RequestBody EnableBarberAccountRequest request
    ) {
        return staffService.createBarberAccount(principal, barberId, request);
    }

    @PostMapping("/{userId}/disable")
    public BarbershopStaffMemberResponse disable(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("userId") UUID userId
    ) {
        return staffService.disable(principal, userId);
    }

    @PostMapping("/{userId}/enable")
    public BarbershopStaffMemberResponse enable(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("userId") UUID userId
    ) {
        return staffService.enable(principal, userId);
    }

    @PostMapping("/{userId}/reset-link")
    public ActionLinkResponse resetLink(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable("userId") UUID userId
    ) {
        return staffService.issueResetLink(principal, userId);
    }
}

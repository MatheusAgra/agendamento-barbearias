package com.barberplatform.scheduling;

import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.scheduling.api.BarbershopAppointmentListResponse;
import com.barberplatform.scheduling.api.BarbershopReportsResponse;
import com.barberplatform.scheduling.api.CreateManualAppointmentRequest;
import com.barberplatform.scheduling.api.CreateTimeBlockRequest;
import com.barberplatform.scheduling.api.StaffAppointmentResponse;
import com.barberplatform.scheduling.api.TimeBlockListResponse;
import com.barberplatform.scheduling.api.TimeBlockResponse;
import com.barberplatform.scheduling.api.UpdateAppointmentStatusRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Endpoints internos do painel operacional da barbearia para agenda, bloqueios e relatórios.
 */
@RestController
@RequestMapping("/api/barbershop")
public class BarbershopSchedulingController {

    private final SchedulingService schedulingService;

    public BarbershopSchedulingController(SchedulingService schedulingService) {
        this.schedulingService = schedulingService;
    }

    @GetMapping("/appointments")
    public BarbershopAppointmentListResponse listAppointments(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String barberId,
            @RequestParam(required = false) String status
    ) {
        return schedulingService.listBarbershopAppointments(principal, from, to, barberId, status);
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public StaffAppointmentResponse createManualAppointment(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) CreateManualAppointmentRequest request
    ) {
        return schedulingService.createManualAppointment(principal, request);
    }

    @RequestMapping(
            path = "/appointments/{id}/status",
            method = {RequestMethod.PATCH, RequestMethod.POST}
    )
    public StaffAppointmentResponse updateAppointmentStatus(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) UpdateAppointmentStatusRequest request
    ) {
        return schedulingService.updateAppointmentStatus(principal, id, request);
    }

    @GetMapping("/time-blocks")
    public TimeBlockListResponse listTimeBlocks(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String barberId
    ) {
        return schedulingService.listTimeBlocks(principal, from, to, barberId);
    }

    @PostMapping("/time-blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public TimeBlockResponse createTimeBlock(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) CreateTimeBlockRequest request
    ) {
        return schedulingService.createTimeBlock(principal, request);
    }

    @DeleteMapping("/time-blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTimeBlock(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable UUID id
    ) {
        schedulingService.deleteTimeBlock(principal, id);
    }

    @GetMapping("/reports")
    public BarbershopReportsResponse getReports(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return schedulingService.getReports(principal, from, to);
    }
}

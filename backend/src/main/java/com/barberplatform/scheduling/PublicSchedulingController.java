package com.barberplatform.scheduling;

import com.barberplatform.scheduling.api.CancelPublicAppointmentRequest;
import com.barberplatform.scheduling.api.CreatePublicAppointmentRequest;
import com.barberplatform.scheduling.api.PublicAppointmentResponse;
import com.barberplatform.scheduling.api.PublicAvailabilityResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints públicos de consulta de horários e gestão de reservas do cliente sem login.
 */
@RestController
@RequestMapping("/api/public/barbershops/{slug}")
public class PublicSchedulingController {

    private final SchedulingService schedulingService;

    public PublicSchedulingController(SchedulingService schedulingService) {
        this.schedulingService = schedulingService;
    }

    @GetMapping("/availability")
    public PublicAvailabilityResponse getAvailability(
            @PathVariable String slug,
            @RequestParam(required = false) String serviceId,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String barberId
    ) {
        return schedulingService.getPublicAvailability(slug, serviceId, date, barberId);
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicAppointmentResponse createAppointment(
            @PathVariable String slug,
            @RequestBody(required = false) CreatePublicAppointmentRequest request
    ) {
        return schedulingService.createPublicAppointment(slug, request);
    }

    @GetMapping("/appointments/lookup")
    public PublicAppointmentResponse lookupAppointment(
            @PathVariable String slug,
            @RequestParam(required = false) String token,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String email
    ) {
        return schedulingService.lookupPublicAppointment(slug, token, code, email);
    }

    @PostMapping("/appointments/cancel")
    public PublicAppointmentResponse cancelAppointment(
            @PathVariable String slug,
            @RequestBody(required = false) CancelPublicAppointmentRequest request
    ) {
        return schedulingService.cancelPublicAppointment(slug, request);
    }
}

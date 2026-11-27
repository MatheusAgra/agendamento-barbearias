package com.barberplatform.platform;

import com.barberplatform.platform.api.BarbershopDetailResponse;
import com.barberplatform.platform.api.BarbershopRow;
import com.barberplatform.platform.api.InvoiceRow;
import com.barberplatform.platform.api.OverviewResponse;
import com.barberplatform.platform.api.PageResponse;
import com.barberplatform.platform.api.SubscriptionRow;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/platform")
public class PlatformReadController {

    private final PlatformReadService service;

    public PlatformReadController(PlatformReadService service) {
        this.service = service;
    }

    @GetMapping("/overview")
    public OverviewResponse overview(@RequestParam(defaultValue = "6") int months) {
        return service.overview(months);
    }

    @GetMapping("/barbershops")
    public PageResponse<BarbershopRow> barbershops(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "all") String filter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "4") int size
    ) {
        return service.barbershops(q, filter, page, size);
    }

    @GetMapping("/barbershops/{id}")
    public BarbershopDetailResponse barbershop(@PathVariable UUID id) {
        return service.barbershop(id);
    }

    @GetMapping("/subscriptions")
    public PageResponse<SubscriptionRow> subscriptions(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return service.subscriptions(q, page, size);
    }

    @GetMapping("/invoices")
    public PageResponse<InvoiceRow> invoices(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "false") boolean overdueOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return service.invoices(q, overdueOnly, page, size);
    }

    @GetMapping("/invoices/{id}")
    public InvoiceRow invoice(@PathVariable UUID id) {
        return service.invoice(id);
    }
}

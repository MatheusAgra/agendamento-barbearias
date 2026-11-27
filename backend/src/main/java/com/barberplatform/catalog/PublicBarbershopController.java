package com.barberplatform.catalog;

import com.barberplatform.catalog.api.PublicBarbershopResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/barbershops")
public class PublicBarbershopController {

    private final PublicBarbershopService publicBarbershopService;

    public PublicBarbershopController(PublicBarbershopService publicBarbershopService) {
        this.publicBarbershopService = publicBarbershopService;
    }

    @GetMapping("/{slug}")
    public PublicBarbershopResponse getBySlug(@PathVariable String slug) {
        return publicBarbershopService.getPublicPage(slug);
    }
}

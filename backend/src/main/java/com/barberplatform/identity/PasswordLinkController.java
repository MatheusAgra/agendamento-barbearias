package com.barberplatform.identity;

import com.barberplatform.identity.api.ConsumePasswordLinkRequest;
import com.barberplatform.identity.api.ConsumePasswordLinkResponse;
import com.barberplatform.identity.api.ValidatePasswordLinkResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/password-links")
public class PasswordLinkController {

    private final PasswordLinkService passwordLinkService;

    public PasswordLinkController(PasswordLinkService passwordLinkService) {
        this.passwordLinkService = passwordLinkService;
    }

    @GetMapping("/validate")
    public ValidatePasswordLinkResponse validate(
            @RequestParam(name = "token", required = false) String token
    ) {
        return passwordLinkService.validate(token);
    }

    @PostMapping("/consume")
    public ConsumePasswordLinkResponse consume(@RequestBody ConsumePasswordLinkRequest request) {
        return passwordLinkService.consume(request);
    }
}

package com.barberplatform.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class OwnerRegistrationController {

    private final OwnerRegistrationService registrationService;

    public OwnerRegistrationController(OwnerRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionController.SessionUser register(@Valid @RequestBody RegisterOwnerRequest request) {
        return registrationService.registerOwner(
                request.name(),
                request.email(),
                request.password(),
                request.documentNumber()
        );
    }

    public record RegisterOwnerRequest(
            @NotBlank(message = "Informe seu nome completo.") String name,
            @NotBlank(message = "Informe um e-mail válido.") String email,
            @NotBlank(message = "Informe uma senha.") String password,
            @NotBlank(message = "Informe um CPF ou CNPJ válido.") String documentNumber
    ) {
    }
}

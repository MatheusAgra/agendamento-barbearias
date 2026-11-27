package com.barberplatform.identity;

import com.barberplatform.identity.api.ForgotPasswordRequest;
import com.barberplatform.identity.api.ForgotPasswordResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ForgotPasswordController {

    private final ForgotPasswordService forgotPasswordService;

    public ForgotPasswordController(ForgotPasswordService forgotPasswordService) {
        this.forgotPasswordService = forgotPasswordService;
    }

    @PostMapping("/api/auth/forgot-password")
    public ForgotPasswordResponse forgotPassword(@RequestBody ForgotPasswordRequest request) {
        forgotPasswordService.requestReset(request.email());
        return new ForgotPasswordResponse(
                "Se houver uma conta ativa com este e-mail, enviaremos as instruções para redefinir sua senha."
        );
    }
}

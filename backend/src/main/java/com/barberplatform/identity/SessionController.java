package com.barberplatform.identity;

import com.barberplatform.barbershops.BarbershopAccessResolver;
import com.barberplatform.identity.api.ChangePasswordRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/session")
@Validated
public class SessionController {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfAuthenticationStrategy csrfAuthenticationStrategy;
    private final AccountPasswordService accountPasswordService;
    private final BarbershopAccessResolver barbershopAccessResolver;

    public SessionController(
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            CsrfAuthenticationStrategy csrfAuthenticationStrategy,
            AccountPasswordService accountPasswordService,
            BarbershopAccessResolver barbershopAccessResolver
    ) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfAuthenticationStrategy = csrfAuthenticationStrategy;
        this.accountPasswordService = accountPasswordService;
        this.barbershopAccessResolver = barbershopAccessResolver;
    }

    @GetMapping
    public SessionResponse getSession(HttpServletRequest request) {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken == null) {
            throw new IllegalStateException("CSRF token was not made available by the security filter");
        }

        AccountPrincipal user = currentAccount(request.getUserPrincipal());
        String barberId = user != null && user.role() == AccountRole.BARBERSHOP_BARBER
                ? barbershopAccessResolver.findBarberIdForUser(user.id()).map(UUID::toString).orElse(null)
                : null;
        return new SessionResponse(
                user != null,
                csrfToken.getToken(),
                csrfToken.getHeaderName(),
                user == null
                        ? null
                        : new SessionUser(user.id(), user.displayName(), user.email(), user.role(), barberId)
        );
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> login(
            @RequestParam("email") @NotBlank @Email @Size(max = 320) String email,
            @RequestParam("password") @NotBlank @Size(max = 1000) String password,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, password)
            );
        } catch (AuthenticationException exception) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (!(authentication.getPrincipal() instanceof AccountPrincipal user)
                || (user.role() != AccountRole.PLATFORM_OWNER
                        && user.role() != AccountRole.PLATFORM_MANAGER
                        && !user.role().isBarbershopStaff())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        request.getSession(true);
        request.changeSessionId();
        csrfAuthenticationStrategy.onAuthentication(authentication, request, response);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody(required = false) ChangePasswordRequest body,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String currentPassword = body == null ? null : body.currentPassword();
        String newPassword = body == null ? null : body.newPassword();

        AccountPrincipal updatedPrincipal = accountPasswordService.changeOwnPassword(
                principal.id(),
                currentPassword,
                newPassword
        );
        Authentication updatedAuthentication = UsernamePasswordAuthenticationToken.authenticated(
                updatedPrincipal,
                null,
                updatedPrincipal.getAuthorities()
        );

        request.getSession(true);
        request.changeSessionId();
        csrfAuthenticationStrategy.onAuthentication(updatedAuthentication, request, response);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(updatedAuthentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        return ResponseEntity.noContent().build();
    }

    private static AccountPrincipal currentAccount(Principal principal) {
        if (principal instanceof Authentication authentication
                && authentication.getPrincipal() instanceof AccountPrincipal accountPrincipal) {
            return accountPrincipal;
        }
        return null;
    }

    public record SessionResponse(
            boolean authenticated,
            String csrfToken,
            String csrfHeaderName,
            SessionUser user
    ) {
    }

    public record SessionUser(String id, String name, String email, AccountRole role, String barberId) {
        public SessionUser(UUID id, String name, String email, AccountRole role) {
            this(id.toString(), name, email, role, null);
        }

        public SessionUser(UUID id, String name, String email, AccountRole role, String barberId) {
            this(id.toString(), name, email, role, barberId);
        }
    }
}

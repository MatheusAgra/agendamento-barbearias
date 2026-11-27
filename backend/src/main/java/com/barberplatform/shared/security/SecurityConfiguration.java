package com.barberplatform.shared.security;

import com.barberplatform.identity.AccountUserDetailsService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
public class SecurityConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    AuthenticationManager authenticationManager(
            AccountUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        repository.setHeaderName("X-CSRF-TOKEN");
        return repository;
    }

    @Bean
    CsrfAuthenticationStrategy csrfAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        return new CsrfAuthenticationStrategy(csrfTokenRepository);
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CsrfTokenRepository csrfTokenRepository,
            SecurityContextRepository securityContextRepository,
            JdbcTemplate jdbcTemplate
    ) throws Exception {
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .ignoringRequestMatchers(
                                "/api/webhooks/asaas",
                                "/api/public/barbershops/**"
                        )
                )
                .securityContext(context -> context
                        .securityContextRepository(securityContextRepository)
                        .requireExplicitSave(true)
                )
                .addFilterAfter(new SessionValidityFilter(jdbcTemplate), SecurityContextHolderFilter.class)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(fixation -> fixation.changeSessionId())
                )
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/session").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/session/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/session/logout").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/forgot-password").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/password-links/validate").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/password-links/consume").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/webhooks/asaas").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/platform-info").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/media/{assetId}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/barbershops/{slug}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/barbershops/{slug}/availability").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/barbershops/{slug}/appointments").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/barbershops/{slug}/appointments/lookup").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/public/barbershops/{slug}/appointments/cancel").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/session/password").authenticated()
                        .requestMatchers("/api/platform/team", "/api/platform/team/**").hasAuthority("PLATFORM_OWNER")
                        .requestMatchers(HttpMethod.GET, "/api/billing/status")
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER", "BARBERSHOP_BARBER")
                        .requestMatchers("/api/billing/**").hasAuthority("BARBERSHOP_OWNER")
                        .requestMatchers(HttpMethod.POST, "/api/barbershop").hasAuthority("BARBERSHOP_OWNER")
                        .requestMatchers("/api/barbershop/staff", "/api/barbershop/staff/**")
                        .hasAuthority("BARBERSHOP_OWNER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/barbershop",
                                "/api/barbershop/services",
                                "/api/barbershop/barbers",
                                "/api/barbershop/hours"
                        )
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER", "BARBERSHOP_BARBER")
                        .requestMatchers(
                                "/api/barbershop/appointments",
                                "/api/barbershop/appointments/**",
                                "/api/barbershop/time-blocks",
                                "/api/barbershop/time-blocks/**"
                        )
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER", "BARBERSHOP_BARBER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/barbershop/reports",
                                "/api/barbershop/notifications"
                        )
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER")
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/barbershop",
                                "/api/barbershop/hours"
                        )
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER")
                        .requestMatchers(
                                "/api/barbershop/logo",
                                "/api/barbershop/services",
                                "/api/barbershop/services/**",
                                "/api/barbershop/barbers",
                                "/api/barbershop/barbers/**"
                        )
                        .hasAnyAuthority("BARBERSHOP_OWNER", "BARBERSHOP_MANAGER")
                        .requestMatchers("/api/barbershop/**").hasAuthority("BARBERSHOP_OWNER")
                        .requestMatchers(HttpMethod.GET, "/api/platform/audit-logs")
                        .hasAnyAuthority("PLATFORM_OWNER", "PLATFORM_MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/platform/**")
                        .hasAnyAuthority("PLATFORM_OWNER", "PLATFORM_MANAGER")
                        .requestMatchers(HttpMethod.PUT, "/api/platform/settings")
                        .hasAuthority("PLATFORM_OWNER")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/platform/barbershops/{id}/suspend",
                                "/api/platform/barbershops/{id}/reactivate",
                                "/api/platform/subscriptions/{id}/cancel"
                        )
                        .hasAnyAuthority("PLATFORM_OWNER", "PLATFORM_MANAGER")
                        .requestMatchers("/api/platform/**").denyAll()
                        .anyRequest().denyAll()
                )
                .requestCache(cache -> cache.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                )
                .logout(logout -> logout
                        .logoutUrl("/api/session/logout")
                        .clearAuthentication(true)
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value()))
                );
        return http.build();
    }
}

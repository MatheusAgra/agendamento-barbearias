package com.barberplatform.identity;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class AccountProvisioningConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.provision-platform-user", havingValue = "true")
    ApplicationRunner platformAccountProvisioningRunner(
            Environment environment,
            PlatformAccountProvisioner provisioner
    ) {
        return args -> {
            String email = required(environment, "PLATFORM_USER_EMAIL");
            String name = required(environment, "PLATFORM_USER_NAME");
            String password = required(environment, "PLATFORM_USER_PASSWORD");
            AccountRole role;
            try {
                role = AccountRole.valueOf(required(environment, "PLATFORM_USER_ROLE"));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "PLATFORM_USER_ROLE must be PLATFORM_OWNER or PLATFORM_MANAGER"
                );
            }

            provisioner.provision(email, name, password, role);
        };
    }

    private static String required(Environment environment, String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must be set for explicit account provisioning");
        }
        return value;
    }
}

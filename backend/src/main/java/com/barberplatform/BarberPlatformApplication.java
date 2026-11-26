package com.barberplatform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.Arrays;

@SpringBootApplication
@EnableScheduling
public class BarberPlatformApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(BarberPlatformApplication.class);
        if (Arrays.asList(args).contains("--app.provision-platform-user=true")) {
            application.setWebApplicationType(WebApplicationType.NONE);
        }
        ConfigurableApplicationContext context = application.run(args);
        if (Arrays.asList(args).contains("--app.provision-platform-user=true")) {
            SpringApplication.exit(context);
        }
    }
}

package com.barberplatform.shared.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class BusinessClockConfiguration {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock businessClock(@Value("${app.business-time-zone}") String businessTimeZone) {
        return Clock.system(ZoneId.of(businessTimeZone));
    }
}

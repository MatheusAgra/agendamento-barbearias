package com.barberplatform.shared.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final Clock businessClock;

    public HealthController(JdbcTemplate jdbcTemplate, Clock businessClock) {
        this.jdbcTemplate = jdbcTemplate;
        this.businessClock = businessClock;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> check() {
        try {
            Integer ok = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            if (ok != null && ok == 1) {
                return ResponseEntity.ok(new HealthResponse("UP", "UP", OffsetDateTime.now(businessClock)));
            }
        } catch (RuntimeException exception) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new HealthResponse("DOWN", "DOWN", OffsetDateTime.now(businessClock)));
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new HealthResponse("DOWN", "DOWN", OffsetDateTime.now(businessClock)));
    }

    public record HealthResponse(String status, String database, OffsetDateTime timestamp) {
    }
}

package com.barberplatform.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AccountUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbcTemplate;

    public AccountUserDetailsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public AccountPrincipal loadUserByUsername(String email) throws UsernameNotFoundException {
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        try {
            return jdbcTemplate.queryForObject("""
                    SELECT id, email, display_name, password_hash, role, enabled, session_version
                    FROM users
                    WHERE email = ?
                    """, (resultSet, rowNumber) -> new AccountPrincipal(
                    resultSet.getObject("id", java.util.UUID.class),
                    resultSet.getString("email"),
                    resultSet.getString("display_name"),
                    AccountRole.valueOf(resultSet.getString("role")),
                    resultSet.getBoolean("enabled"),
                    resultSet.getString("password_hash"),
                    resultSet.getLong("session_version")
            ), normalizedEmail);
        } catch (org.springframework.dao.EmptyResultDataAccessException exception) {
            throw new UsernameNotFoundException("Account was not found");
        }
    }
}

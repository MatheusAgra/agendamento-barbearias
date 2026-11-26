package com.barberplatform.shared.security;

import com.barberplatform.identity.AccountPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Garante no banco que a conta autenticada na sessão segue ativa e com a versão de sessão vigente.
 */
public class SessionValidityFilter extends OncePerRequestFilter {

    private final JdbcTemplate jdbcTemplate;

    public SessionValidityFilter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            if (!isSessionStillValid(principal)) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                if (isSessionReadRequest(request)) {
                    filterChain.doFilter(request, response);
                    return;
                }
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private boolean isSessionStillValid(AccountPrincipal principal) {
        List<UserSessionState> rows = jdbcTemplate.query("""
                SELECT enabled, session_version
                FROM users
                WHERE id = ?
                """,
                (rs, rowNum) -> new UserSessionState(rs.getBoolean("enabled"), rs.getLong("session_version")),
                principal.id()
        );
        if (rows.isEmpty()) {
            return false;
        }
        UserSessionState state = rows.getFirst();
        return state.enabled() && state.sessionVersion() == principal.sessionVersion();
    }

    private static boolean isSessionReadRequest(HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) {
            return false;
        }
        String contextPath = request.getContextPath();
        String uri = request.getRequestURI();
        String path = contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)
                ? uri.substring(contextPath.length())
                : uri;
        return "/api/session".equals(path);
    }

    private record UserSessionState(boolean enabled, long sessionVersion) {
    }
}

package com.example.job.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 为 /api/v1/admin/** 提供与 app.security.api-key 对齐的 X-API-Key 鉴权（授予 ROLE_API），便于本地无 ADMIN 账号时触发运维接口。
 */
@Component
public class AdminApiKeyAuthenticationFilter extends OncePerRequestFilter implements Ordered {

    @Value("${app.security.api-key:}")
    private String apiKey;

    @Override
    public int getOrder() {
        return 90;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path == null || !path.startsWith("/api/v1/admin/");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        if (!StringUtils.hasText(apiKey)) {
            filterChain.doFilter(request, response);
            return;
        }
        String header = request.getHeader("X-API-Key");
        if (!apiKey.equals(header)) {
            filterChain.doFilter(request, response);
            return;
        }
        var auth =
                new UsernamePasswordAuthenticationToken(
                        "admin-api-key", null, List.of(new SimpleGrantedAuthority("ROLE_API")));
        SecurityContextHolder.getContext().setAuthentication(auth);
        filterChain.doFilter(request, response);
    }
}

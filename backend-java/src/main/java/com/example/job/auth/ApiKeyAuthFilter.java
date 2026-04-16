package com.example.job.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.core.Ordered;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 旧版服务间 X-API-Key。用户 JWT 请求走 {@link JwtAuthenticationFilter}，此处跳过 /api/v1。
 */
public class ApiKeyAuthFilter extends OncePerRequestFilter implements Ordered {

    @Override
    public int getOrder() {
        return 110;
    }

    private final String expectedKey;

    public ApiKeyAuthFilter(String expectedKey) {
        this.expectedKey = expectedKey;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/")) {
            return true;
        }
        return path.startsWith("/api/health")
                || path.startsWith("/api/test-algo")
                || path.startsWith("/actuator/")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-ui");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        if (!StringUtils.hasText(expectedKey)) {
            // 未配置服务间 Key 时：为批量种子接口授予 ROLE_API，便于本地脚本入库（生产务必配置 app.security.api-key）
            String path = request.getRequestURI();
            if (path.startsWith("/api/seed")) {
                var auth = new UsernamePasswordAuthenticationToken(
                        "dev-seed", null, List.of(new SimpleGrantedAuthority("ROLE_API")));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
            filterChain.doFilter(request, response);
            return;
        }

        String key = request.getHeader("X-API-Key");
        if (!expectedKey.equals(key)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"error\":\"unauthorized\",\"code\":\"INVALID_API_KEY\"}");
            return;
        }

        var auth = new UsernamePasswordAuthenticationToken(
                "api-key", null, List.of(new SimpleGrantedAuthority("ROLE_API")));
        SecurityContextHolder.getContext().setAuthentication(auth);
        filterChain.doFilter(request, response);
    }
}

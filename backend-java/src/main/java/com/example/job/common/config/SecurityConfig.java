package com.example.job.common.config;

import com.example.job.auth.AdminApiKeyAuthenticationFilter;
import com.example.job.auth.ApiKeyAuthFilter;
import com.example.job.auth.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AdminApiKeyAuthenticationFilter adminApiKeyAuthenticationFilter,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            ApiKeyAuthFilter apiKeyAuthFilter) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/health",
                                "/actuator/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/jobs").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/jobs/hot").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/jobs/*/similar").permitAll()
                        .requestMatchers("/api/v1/admin/**")
                        .hasAnyRole("ADMIN", "API")
                        .requestMatchers(HttpMethod.POST, "/api/v1/ai/public-assistant").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/ai/chat/turn").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/ai/chat/turn/stream").permitAll()
                        .requestMatchers("/api/test-algo").permitAll()
                        .anyRequest().authenticated())
                // 锚点须为 Security 已注册序位的 Filter，不可锚在自定义 JwtAuthenticationFilter 上
                .addFilterBefore(adminApiKeyAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public ApiKeyAuthFilter apiKeyAuthFilter(@Value("${app.security.api-key:}") String apiKey) {
        return new ApiKeyAuthFilter(apiKey);
    }
}

package com.waygo.platform.config;

import com.waygo.identity.service.AuthService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class ApiSecurity {
  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, ApiFilter apiFilter) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .formLogin(form -> form.disable())
        .httpBasic(basic -> basic.disable())
        .logout(logout -> logout.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
        .addFilterBefore(apiFilter, UsernamePasswordAuthenticationFilter.class)
        .build();
  }

  @Bean
  ApiFilter apiFilter(AuthService auth, ObjectMapper mapper) {
    return new ApiFilter(auth, mapper);
  }

  @Bean
  org.springframework.security.core.userdetails.UserDetailsService cookieSessionAuthentication() {
    return username -> {
      throw new org.springframework.security.core.userdetails.UsernameNotFoundException(
          "WAYGO authenticates users with its server-side session cookie");
    };
  }

  static final class ApiFilter extends OncePerRequestFilter {
    private static final java.util.Set<String> PUBLIC_POST =
        java.util.Set.of(
            "/auth/register",
            "/auth/verify",
            "/auth/login",
            "/auth/password/reset-request",
            "/auth/password/reset");
    private final AuthService auth;
    private final ObjectMapper mapper;

    ApiFilter(AuthService auth, ObjectMapper mapper) {
      this.auth = auth;
      this.mapper = mapper;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
      if (!request.getRequestURI().startsWith("/api/v1/")) {
        chain.doFilter(request, response);
        return;
      }
      request.setAttribute("waygo.response", response);
      String requestId = UUID.randomUUID().toString();
      response.setHeader("X-Request-Id", requestId);
      request.setAttribute("waygo.requestId", requestId);
      if (request.getMethod().equals("GET") && !request.getRequestURI().equals("/api/v1/auth/csrf"))
        response.setHeader("Cache-Control", "no-store");
      try {
        String path = request.getRequestURI().substring("/api/v1".length());
        boolean publicRequest =
            path.equals("/auth/csrf")
                || (request.getMethod().equals("POST") && PUBLIC_POST.contains(path))
                || (request.getMethod().equals("GET")
                    && path.matches("/users/[1-9][0-9]*/(?:profile|avatar)"));
        Long userId = null;
        if (!path.equals("/auth/csrf")) {
          String session =
              request.getCookies() == null
                  ? null
                  : java.util.Arrays.stream(request.getCookies())
                      .filter(cookie -> AuthService.SESSION_COOKIE.equals(cookie.getName()))
                      .map(jakarta.servlet.http.Cookie::getValue)
                      .findFirst()
                      .orElse(null);
          if (session != null) userId = auth.requireSessionValueForFilter(session);
          else if (!publicRequest)
            throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
        }
        if (userId != null) request.setAttribute("waygo.userId", userId);
        if (request.getMethod().equals("POST")
            || request.getMethod().equals("PATCH")
            || request.getMethod().equals("PUT")
            || request.getMethod().equals("DELETE")) {
          if (!auth.csrfValid(request))
            throw new ApiError(ApiStatus.FORBIDDEN, "CSRF_INVALID", "请求令牌已失效，请刷新后重试");
          if (request.getMethod().equals("POST") && path.equals("/auth/login") && userId != null)
            throw new ApiError(ApiStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "当前浏览器已有有效会话，请先退出登录");
        }
        if ((path.equals("/trips") || path.startsWith("/trips/"))
            && userId != null
            && !auth.eligible(userId))
          throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先验证邮箱并完善昵称");
        chain.doFilter(request, response);
      } catch (ApiError error) {
        response.setStatus(error.status());
        response.setContentType("application/json;charset=UTF-8");
        var body = new LinkedHashMap<String, Object>();
        body.put("code", error.code());
        body.put("message", error.getMessage());
        body.put("requestId", requestId);
        if (!error.fieldErrors().isEmpty()) body.put("fieldErrors", error.fieldErrors());
        mapper.writeValue(response.getWriter(), body);
      }
    }
  }
}

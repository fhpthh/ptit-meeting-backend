
package org.ptit.meeting.modules.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.common.wrapper.BaseResponse;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.service.TokenService;
import org.ptit.meeting.utils.MessageUtil;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private static final String HEADER_AUTHORIZATION = "Authorization";
  private static final String BEARER_PREFIX = "Bearer ";
  private static final Set<String> ALLOWED_PATHS_WHEN_MUST_CHANGE_PASSWORD = Set.of(
      "/api/v1/auth/me",
      "/api/v1/auth/change-password",
      "/api/v1/auth/change-password-first-time",
      "/api/v1/auth/logout",
      "/api/v1/auth/refresh",
      "/api/v1/auth/login"
  );

  private final JwtTokenProvider jwtTokenProvider;
  private final TokenService tokenService;
  private final ObjectMapper objectMapper;
  private final MessageUtil messageUtil;

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return path.startsWith("/internal/v1/recording-jobs/")
        || path.startsWith("/internal/v1/recording-credentials/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      HttpServletResponse response,
      FilterChain filterChain
  ) throws ServletException, IOException {
    try {
      String jwt = extractJwtFromRequest(request);

      if (jwt != null && jwtTokenProvider.validateToken(jwt)) {
        String jwtId = jwtTokenProvider.extractJwtId(jwt);

        // Kiểm tra xem token có nằm trong Blacklist của Redis không
        if (tokenService.isTokenBlacklisted(jwtId)) {
          log.warn("(doFilterInternal) Token is blacklisted: jwtId={}", jwtId);
        } else {
          // Chặn cứng các API khác nếu tài khoản bắt buộc đổi mật khẩu lần đầu
          if (jwtTokenProvider.extractMustChangePassword(jwt)
              && !isAllowedWhenMustChangePassword(request)) {
            writeMustChangePasswordError(response);
            return;
          }

          // Trích xuất trực tiếp CustomUserDetails từ JWT Claims (0 query Database)
          CustomUserDetails userDetails = jwtTokenProvider.extractUserDetails(jwt);

          UsernamePasswordAuthenticationToken authentication =
              new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
          authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

          SecurityContextHolder.getContext().setAuthentication(authentication);
        }
      }
    } catch (Exception e) {
      log.error("(doFilterInternal) Cannot set user authentication: {}", e.getMessage());
      SecurityContextHolder.clearContext();
    }

    filterChain.doFilter(request, response);
  }

  private boolean isAllowedWhenMustChangePassword(HttpServletRequest request) {
    if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
      return true;
    }
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return ALLOWED_PATHS_WHEN_MUST_CHANGE_PASSWORD.contains(path)
        || path.startsWith("/api/v1/auth/outlook/");
  }

  private void writeMustChangePasswordError(HttpServletResponse response) throws IOException {
    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");

    BaseResponse<Object> errorResponse = BaseResponse.error(
        StatusCode.AUTHORIZATION_FAILED.getCode(),
        AuthErrorConstants.MUST_CHANGE_PASSWORD,
        messageUtil.getMessage(AuthErrorConstants.MUST_CHANGE_PASSWORD),
        null
    );

    response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
  }

  private String extractJwtFromRequest(HttpServletRequest request) {
    String bearerToken = request.getHeader(HEADER_AUTHORIZATION);
    if (bearerToken != null && bearerToken.startsWith(BEARER_PREFIX)) {
      return bearerToken.substring(BEARER_PREFIX.length());
    }
    return null;
  }
}

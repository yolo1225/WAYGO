package com.waygo.platform.security;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class SecurityContext {
  private SecurityContext() {}

  public static long userId() {
    ServletRequestAttributes attributes =
        (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
    HttpServletRequest request = attributes.getRequest();
    Object userId = request.getAttribute("waygo.userId");
    if (userId instanceof Long value) return value;
    throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
  }
}

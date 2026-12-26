package com.waygo.identity.service;

import com.waygo.identity.dto.response.AvatarResponse;
import com.waygo.identity.dto.response.CsrfResponse;
import com.waygo.identity.dto.response.LoginResponse;
import com.waygo.identity.dto.response.OwnProfileResponse;
import com.waygo.identity.dto.response.PublicProfileResponse;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.JsonNode;

public interface AuthService {
  String SESSION_COOKIE = "WAYGO_SESSION";
  String CSRF_COOKIE = "WAYGO_CSRF";

  CsrfResponse csrf(HttpServletRequest request);

  void register(String email, String password);

  void verify(String token);

  LoginResponse login(String email, String password, HttpServletRequest request);

  void logout(HttpServletRequest request);

  void requestReset(String email);

  void reset(String token, String newPassword);

  OwnProfileResponse me(HttpServletRequest request);

  OwnProfileResponse patchProfile(HttpServletRequest request, JsonNode patch);

  PublicProfileResponse publicProfile(HttpServletRequest request, String requestedId);

  void requireEligibleUser();

  Long findSessionUser(HttpServletRequest request);

  boolean sessionActive(String token, long userId);

  long publicViewer();

  byte[] avatar(HttpServletRequest request, String userId);

  AvatarResponse uploadAvatar(
      HttpServletRequest request, String filename, byte[] bytes, String contentType);

  boolean eligible(long userId);

  boolean csrfValid(HttpServletRequest request, boolean authenticated);
}

package com.waygo.identity.api;

import com.waygo.identity.application.ApiStatus;
import com.waygo.identity.application.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
  private final AuthService auth;

  public AuthController(AuthService auth) {
    this.auth = auth;
  }

  @GetMapping("/auth/csrf")
  public Map<String, String> csrf(jakarta.servlet.http.HttpServletRequest request) {
    return Map.of("token", auth.csrf(request));
  }

  @PostMapping("/auth/register")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.ACCEPTED)
  public Map<String, Boolean> register(@Valid @RequestBody Credentials credentials) {
    auth.register(credentials.email(), credentials.password());
    return Map.of("accepted", true);
  }

  @PostMapping("/auth/verify")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
  public void verify(@Valid @RequestBody TokenRequest request) {
    auth.verify(request.token());
  }

  @PostMapping("/auth/login")
  public Map<String, Object> login(
      @Valid @RequestBody Credentials credentials,
      jakarta.servlet.http.HttpServletRequest request) {
    return auth.login(credentials.email(), credentials.password(), request);
  }

  @PostMapping("/auth/logout")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(jakarta.servlet.http.HttpServletRequest request) {
    auth.logout(request);
  }

  @PostMapping("/auth/password/reset-request")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.ACCEPTED)
  public Map<String, Boolean> resetRequest(@Valid @RequestBody EmailRequest request) {
    auth.requestReset(request.email());
    return Map.of("accepted", true);
  }

  @PostMapping("/auth/password/reset")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
  public void reset(@Valid @RequestBody ResetRequest request) {
    auth.reset(request.token(), request.newPassword());
  }

  @GetMapping("/me")
  public Map<String, Object> me(jakarta.servlet.http.HttpServletRequest request) {
    return auth.me(request);
  }

  @PatchMapping("/me/profile")
  public Map<String, Object> patchProfile(
      @org.springframework.web.bind.annotation.RequestBody tools.jackson.databind.JsonNode request,
      jakarta.servlet.http.HttpServletRequest servletRequest) {
    return auth.patchProfile(servletRequest, request);
  }

  @org.springframework.web.bind.annotation.PutMapping("/me/avatar")
  public Map<String, Object> avatarUpload(
      @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
      jakarta.servlet.http.HttpServletRequest request)
      throws java.io.IOException {
    return auth.uploadAvatar(
        request, file.getOriginalFilename(), file.getBytes(), file.getContentType());
  }

  @GetMapping("/users/{userId}/profile")
  public Map<String, Object> publicProfile(
      @org.springframework.web.bind.annotation.PathVariable String userId,
      jakarta.servlet.http.HttpServletRequest request) {
    auth.publicViewer();
    return auth.publicProfile(request, userId);
  }

  @GetMapping("/users/{userId}/avatar")
  public org.springframework.http.ResponseEntity<byte[]> avatar(
      @org.springframework.web.bind.annotation.PathVariable String userId,
      jakarta.servlet.http.HttpServletRequest request) {
    byte[] image = auth.avatar(request, userId);
    return org.springframework.http.ResponseEntity.ok()
        .contentType(org.springframework.http.MediaType.IMAGE_PNG)
        .header("Cache-Control", "no-store")
        .body(image);
  }

  @GetMapping("/trips")
  public Map<String, Object> trips() {
    auth.requireEligibleUser();
    Map<String, Object> result = new java.util.LinkedHashMap<>();
    result.put("items", java.util.List.of());
    result.put("nextCursor", null);
    return result;
  }

  @GetMapping("/trips/{id}")
  public void trip(@org.springframework.web.bind.annotation.PathVariable String id) {
    auth.requireEligibleUser();
    throw new AuthService.ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不存在");
  }

  public record Credentials(
      @Email @NotBlank @Size(max = AuthService.EMAIL_MAXIMUM_LENGTH) String email,
      @NotBlank
          @Size(min = AuthService.PASSWORD_MINIMUM_BYTES, max = AuthService.PASSWORD_MAXIMUM_BYTES)
          String password) {}

  public record EmailRequest(
      @Email @NotBlank @Size(max = AuthService.EMAIL_MAXIMUM_LENGTH) String email) {}

  public record TokenRequest(@NotBlank String token) {}

  public record ResetRequest(
      @NotBlank String token,
      @NotBlank
          @Size(min = AuthService.PASSWORD_MINIMUM_BYTES, max = AuthService.PASSWORD_MAXIMUM_BYTES)
          String newPassword) {}
}

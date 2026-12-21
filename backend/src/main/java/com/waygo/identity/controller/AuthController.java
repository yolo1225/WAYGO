package com.waygo.identity.controller;

import com.waygo.identity.dto.request.CredentialsRequest;
import com.waygo.identity.dto.request.EmailRequest;
import com.waygo.identity.dto.request.ResetRequest;
import com.waygo.identity.dto.request.TokenRequest;
import com.waygo.identity.dto.response.AcceptedResponse;
import com.waygo.identity.dto.response.AvatarResponse;
import com.waygo.identity.dto.response.CsrfResponse;
import com.waygo.identity.dto.response.LoginResponse;
import com.waygo.identity.dto.response.OwnProfileResponse;
import com.waygo.identity.dto.response.PublicProfileResponse;
import com.waygo.identity.service.AuthService;
import jakarta.validation.Valid;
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
  public CsrfResponse csrf(jakarta.servlet.http.HttpServletRequest request) {
    return new CsrfResponse(auth.csrf(request));
  }

  @PostMapping("/auth/register")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.ACCEPTED)
  public AcceptedResponse register(@Valid @RequestBody CredentialsRequest credentials) {
    auth.register(credentials.email(), credentials.password());
    return new AcceptedResponse(true);
  }

  @PostMapping("/auth/verify")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
  public void verify(@Valid @RequestBody TokenRequest request) {
    auth.verify(request.token());
  }

  @PostMapping("/auth/login")
  public LoginResponse login(
      @Valid @RequestBody CredentialsRequest credentials,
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
  public AcceptedResponse resetRequest(@Valid @RequestBody EmailRequest request) {
    auth.requestReset(request.email());
    return new AcceptedResponse(true);
  }

  @PostMapping("/auth/password/reset")
  @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
  public void reset(@Valid @RequestBody ResetRequest request) {
    auth.reset(request.token(), request.newPassword());
  }

  @GetMapping("/me")
  public OwnProfileResponse me(jakarta.servlet.http.HttpServletRequest request) {
    return auth.me(request);
  }

  @PatchMapping("/me/profile")
  public OwnProfileResponse patchProfile(
      @org.springframework.web.bind.annotation.RequestBody tools.jackson.databind.JsonNode request,
      jakarta.servlet.http.HttpServletRequest servletRequest) {
    return auth.patchProfile(servletRequest, request);
  }

  @org.springframework.web.bind.annotation.PutMapping("/me/avatar")
  public AvatarResponse avatarUpload(
      @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
      jakarta.servlet.http.HttpServletRequest request)
      throws java.io.IOException {
    return auth.uploadAvatar(
        request, file.getOriginalFilename(), file.getBytes(), file.getContentType());
  }

  @GetMapping("/users/{userId}/profile")
  public PublicProfileResponse publicProfile(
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
}

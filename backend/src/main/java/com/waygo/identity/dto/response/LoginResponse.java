package com.waygo.identity.dto.response;

public record LoginResponse(String userId, boolean emailVerified, boolean profileComplete) {}

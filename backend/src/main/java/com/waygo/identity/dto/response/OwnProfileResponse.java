package com.waygo.identity.dto.response;

import java.util.List;

public record OwnProfileResponse(
    String userId,
    String nickname,
    String school,
    String college,
    String gender,
    String avatarUrl,
    String email,
    boolean emailVerified,
    boolean profileComplete,
    List<String> roles,
    List<String> permissions) {}

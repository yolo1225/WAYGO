package com.waygo.identity.dto.response;

public record PublicProfileResponse(
    String userId,
    String nickname,
    String school,
    String college,
    String gender,
    String avatarUrl) {}

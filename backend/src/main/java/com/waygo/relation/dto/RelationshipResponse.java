package com.waygo.relation.dto;

public record RelationshipResponse(
    String userId, boolean following, boolean followedBy, boolean mutual) {}

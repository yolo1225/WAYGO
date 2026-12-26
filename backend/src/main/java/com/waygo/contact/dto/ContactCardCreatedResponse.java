package com.waygo.contact.dto;

public record ContactCardCreatedResponse(
    String cardId, String senderId, String recipientId, String kind) {}

package com.waygo.chat.dto;

public record MessageResponse(
    String messageId,
    String conversationId,
    String seq,
    String senderId,
    String kind,
    String clientMessageId,
    String text,
    String systemCode,
    String createdAt) {}

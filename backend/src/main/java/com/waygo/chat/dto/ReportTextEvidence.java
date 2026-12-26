package com.waygo.chat.dto;

public record ReportTextEvidence(
    int relativePosition,
    String messageId,
    String conversationId,
    String senderId,
    String createdAt,
    String text) {}

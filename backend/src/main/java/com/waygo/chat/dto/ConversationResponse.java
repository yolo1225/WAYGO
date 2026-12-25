package com.waygo.chat.dto;

public record ConversationResponse(
    String conversationId,
    String kind,
    String tripId,
    String peerUserId,
    String title,
    long unreadCount,
    MessageResponse lastVisibleMessage,
    boolean canSend,
    Integer remainingDirectMessages,
    String readOnlyReason,
    String writeUntil) {}

package com.waygo.contact.dto;

import java.util.List;

public record ContactRequestResponse(
    String requestId,
    String tripId,
    String requesterId,
    String recipientId,
    String status,
    String requesterDecision,
    String recipientDecision,
    List<ContactCardSummary> cards) {
  public ContactRequestResponse {
    cards = List.copyOf(cards);
  }

  public record ContactCardSummary(String cardId, String senderId, boolean valid) {}
}

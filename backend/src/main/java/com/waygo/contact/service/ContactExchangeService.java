package com.waygo.contact.service;

import com.waygo.contact.dto.ContactCardCreatedResponse;
import com.waygo.contact.dto.ContactCardRequest;
import com.waygo.contact.dto.ContactCardResponse;
import com.waygo.contact.dto.ContactRequestPage;
import com.waygo.contact.dto.ContactRequestResponse;

public interface ContactExchangeService {
  ContactRequestResponse create(long userId, String tripId, String recipientId);

  ContactRequestPage list(
      long userId, String direction, String status, String tripId, int limit, String cursor);

  ContactRequestResponse accept(long userId, String requestId);

  ContactRequestResponse reject(long userId, String requestId);

  ContactRequestResponse skip(long userId, String requestId);

  ContactRequestResponse close(long userId, String requestId);

  ContactCardCreatedResponse share(long userId, String requestId, ContactCardRequest request);

  ContactCardResponse readCard(long userId, String cardId);

  void withdraw(long userId, String cardId);
}

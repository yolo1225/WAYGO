package com.waygo.contact.controller;

import com.waygo.contact.dto.ContactCardRequest;
import com.waygo.contact.dto.ContactRequestPage;
import com.waygo.contact.dto.ContactRequestResponse;
import com.waygo.contact.dto.CreateContactRequest;
import com.waygo.contact.service.ContactExchangeService;
import com.waygo.platform.security.SecurityContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ContactExchangeController {
  private static final int DEFAULT_PAGE_SIZE = 20;
  private final ContactExchangeService contacts;

  public ContactExchangeController(ContactExchangeService contacts) {
    this.contacts = contacts;
  }

  @PostMapping("/trips/{tripId}/contact-requests")
  public ResponseEntity<ContactRequestResponse> create(
      @PathVariable String tripId, @RequestBody CreateContactRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            contacts.create(
                SecurityContext.userId(), tripId, request == null ? null : request.recipientId()));
  }

  @GetMapping("/me/contact-requests")
  public ContactRequestPage list(HttpServletRequest request) {
    return contacts.list(
        SecurityContext.userId(),
        request.getParameter("direction"),
        request.getParameter("status"),
        request.getParameter("tripId"),
        parseLimit(request.getParameter("limit")),
        request.getParameter("cursor"));
  }

  @PostMapping("/contact-requests/{requestId}/accept")
  public ContactRequestResponse accept(@PathVariable String requestId) {
    return contacts.accept(SecurityContext.userId(), requestId);
  }

  @PostMapping("/contact-requests/{requestId}/reject")
  public ContactRequestResponse reject(@PathVariable String requestId) {
    return contacts.reject(SecurityContext.userId(), requestId);
  }

  @PostMapping("/contact-requests/{requestId}/skip-card")
  public ContactRequestResponse skip(@PathVariable String requestId) {
    return contacts.skip(SecurityContext.userId(), requestId);
  }

  @PostMapping("/contact-requests/{requestId}/close")
  public ContactRequestResponse close(@PathVariable String requestId) {
    return contacts.close(SecurityContext.userId(), requestId);
  }

  @PostMapping("/contact-requests/{requestId}/cards")
  public ResponseEntity<?> share(
      @PathVariable String requestId, @RequestBody ContactCardRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(contacts.share(SecurityContext.userId(), requestId, request));
  }

  @GetMapping("/contact-cards/{cardId}")
  public ResponseEntity<?> card(@PathVariable String cardId) {
    return ResponseEntity.ok()
        .header("Cache-Control", "no-store")
        .body(contacts.readCard(SecurityContext.userId(), cardId));
  }

  @DeleteMapping("/contact-cards/{cardId}")
  public ResponseEntity<Void> withdraw(@PathVariable String cardId) {
    contacts.withdraw(SecurityContext.userId(), cardId);
    return ResponseEntity.noContent().header("Cache-Control", "no-store").build();
  }

  private static int parseLimit(String raw) {
    if (raw == null || raw.isBlank()) return DEFAULT_PAGE_SIZE;
    try {
      return Integer.parseInt(raw);
    } catch (NumberFormatException exception) {
      return 0;
    }
  }
}

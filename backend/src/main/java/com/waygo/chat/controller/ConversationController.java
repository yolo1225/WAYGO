package com.waygo.chat.controller;

import com.waygo.chat.dto.*;
import com.waygo.chat.service.ConversationService;
import com.waygo.platform.security.SecurityContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ConversationController {
  private final ConversationService service;

  public ConversationController(ConversationService service) {
    this.service = service;
  }

  @PostMapping("/users/{userId}/conversation")
  public ConversationIdResponse direct(@PathVariable long userId, HttpServletRequest request) {
    return service.direct(SecurityContext.userId(), userId, null);
  }

  @PostMapping("/trips/{tripId}/consultation")
  public ConversationIdResponse consult(@PathVariable long tripId) {
    return service.consult(SecurityContext.userId(), tripId);
  }

  @GetMapping("/conversations")
  public ChatPage<ConversationResponse> list(
      @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
    return service.listPage(SecurityContext.userId(), limit, cursor);
  }

  @GetMapping("/conversations/{id}/messages")
  public ChatPage<MessageResponse> messages(
      @PathVariable long id,
      @RequestParam(required = false) Long beforeSeq,
      @RequestParam(required = false) Long afterSeq,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return service.messages(SecurityContext.userId(), id, beforeSeq, afterSeq, limit, cursor);
  }

  @PutMapping("/conversations/{id}/read")
  public ReadResponse read(@PathVariable long id, @RequestBody Map<String, String> body) {
    return service.read(SecurityContext.userId(), id, Long.parseLong(body.get("readSeq")));
  }

  @GetMapping("/conversations/{id}/members")
  public ChatPage<MemberResponse> members(
      @PathVariable long id,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return service.membersPage(SecurityContext.userId(), id, limit, cursor);
  }
}

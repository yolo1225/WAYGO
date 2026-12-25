package com.waygo.relation.controller;

import com.waygo.platform.security.SecurityContext;
import com.waygo.relation.dto.RelationshipResponse;
import com.waygo.relation.service.RelationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RelationController {
  private final RelationService relations;

  public RelationController(RelationService relations) {
    this.relations = relations;
  }

  @GetMapping("/users/{userId}/relationship")
  public RelationshipResponse relationship(@PathVariable long userId) {
    return relations.relationship(SecurityContext.userId(), userId);
  }

  @PutMapping("/me/follows/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void follow(@PathVariable long userId) {
    relations.follow(SecurityContext.userId(), userId, true);
  }

  @DeleteMapping("/me/follows/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unfollow(@PathVariable long userId) {
    relations.follow(SecurityContext.userId(), userId, false);
  }
}

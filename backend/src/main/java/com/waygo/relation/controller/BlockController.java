package com.waygo.relation.controller;

import com.waygo.platform.security.SecurityContext;
import com.waygo.relation.dto.BlockPage;
import com.waygo.relation.service.BlockService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/blocks")
public class BlockController {
  private final BlockService blocks;

  public BlockController(BlockService blocks) {
    this.blocks = blocks;
  }

  @GetMapping
  public BlockPage list(
      @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
    return blocks.list(SecurityContext.userId(), limit, cursor);
  }

  @PutMapping("/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void block(@PathVariable long userId) {
    blocks.setBlocked(SecurityContext.userId(), userId, true);
  }

  @DeleteMapping("/{userId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void unblock(@PathVariable long userId) {
    blocks.setBlocked(SecurityContext.userId(), userId, false);
  }
}

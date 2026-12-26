package com.waygo.relation.service;

import com.waygo.relation.dto.BlockPage;

public interface BlockService {
  void setBlocked(long actor, long target, boolean blocked);

  BlockPage list(long actor, int limit, String cursor);
}

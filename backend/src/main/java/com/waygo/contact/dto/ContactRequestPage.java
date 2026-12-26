package com.waygo.contact.dto;

import java.util.List;

public record ContactRequestPage(List<ContactRequestResponse> items, String nextCursor) {
  public ContactRequestPage {
    items = List.copyOf(items);
  }
}

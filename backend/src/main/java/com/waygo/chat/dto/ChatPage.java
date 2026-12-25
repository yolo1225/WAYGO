package com.waygo.chat.dto;

import java.util.List;

public record ChatPage<T>(List<T> items, String nextCursor) {}

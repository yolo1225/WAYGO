package com.waygo.trip.dto.response;

import tools.jackson.databind.JsonNode;

public record TripDraftResponse(String draftId, String version, JsonNode fields) {}

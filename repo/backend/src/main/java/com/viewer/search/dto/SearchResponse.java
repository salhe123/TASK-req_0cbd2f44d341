package com.viewer.search.dto;

import java.util.List;
import java.util.UUID;

public record SearchResponse(String scope, List<Hit> hits) {

    public record Hit(String type, UUID id, UUID projectId, String title, String snippet, double rank) {}
}

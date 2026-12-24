package com.busbooking.service;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Safely parses stored {@code amenities_json} strings into immutable string lists.
 * Returns an empty list for null, blank, or malformed payloads without inventing amenities.
 */
@Component
public class AmenitiesParser {

    private static final Logger log = LoggerFactory.getLogger(AmenitiesParser.class);

    private final ObjectMapper objectMapper;

    public AmenitiesParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<String> parse(String amenitiesJson, Long busId) {
        if (amenitiesJson == null || amenitiesJson.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(amenitiesJson);
            if (root == null || !root.isArray()) {
                log.warn("Unexpected non-array amenities JSON for busId={}", busId);
                return List.of();
            }
            List<String> result = new ArrayList<>();
            for (JsonNode element : root) {
                if (element != null && element.isString()) {
                    String value = element.asString().trim();
                    if (!value.isEmpty()) {
                        result.add(value);
                    }
                }
            }
            return List.copyOf(result);
        } catch (JacksonException ex) {
            log.warn("Malformed amenities JSON for busId={}", busId);
            return List.of();
        }
    }
}

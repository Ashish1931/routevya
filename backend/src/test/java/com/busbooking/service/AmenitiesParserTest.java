package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AmenitiesParserTest {

    private final AmenitiesParser parser = new AmenitiesParser(new ObjectMapper());

    @Test
    void parsesValidJsonArrayAndTrimsValues() {
        List<String> result = parser.parse("[\"AC\", \" Charging Point \", \"\"]", 1L);
        assertThat(result).containsExactly("AC", "Charging Point");
    }

    @Test
    void returnsEmptyListForNullBlankMalformedOrNonArrayJson() {
        assertThat(parser.parse(null, 1L)).isEmpty();
        assertThat(parser.parse("   ", 1L)).isEmpty();
        assertThat(parser.parse("{bad-json", 1L)).isEmpty();
        assertThat(parser.parse("{\"ac\":true}", 1L)).isEmpty();
        assertThat(parser.parse("[123, true, null]", 1L)).isEmpty();
    }
}

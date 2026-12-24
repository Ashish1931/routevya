package com.busbooking.dto;

import java.util.List;

public record BusSearchResponse(
        List<BusSearchResultDto> results,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {}

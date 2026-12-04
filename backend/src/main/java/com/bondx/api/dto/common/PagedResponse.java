package com.bondx.api.dto.common;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Immutable paginated response wrapper isolating API callers from Spring Data {@link Page} internals.
 */
public record PagedResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {
    public PagedResponse {
        content = content == null ? List.of() : List.copyOf(content);
    }

    public static <T> PagedResponse<T> from(Page<T> springPage) {
        return new PagedResponse<>(
                springPage.getContent(),
                springPage.getNumber(),
                springPage.getSize(),
                springPage.getTotalElements(),
                springPage.getTotalPages(),
                springPage.isLast()
        );
    }
}

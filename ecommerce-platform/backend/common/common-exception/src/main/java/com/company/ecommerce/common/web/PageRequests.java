package com.company.ecommerce.common.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/** Builds a {@link Pageable} from untrusted query parameters: capped size and whitelisted sort fields. */
public final class PageRequests {

    public static final int MAX_SIZE = 100;

    private PageRequests() {
    }

    /**
     * @param sort          format {@code field} or {@code field,asc|desc}; unknown fields fall back to the default
     * @param allowedFields entity property names clients may sort by
     */
    public static Pageable of(int page, int size, String sort, Set<String> allowedFields, String defaultField) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);

        String field = defaultField;
        Sort.Direction direction = Sort.Direction.DESC;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            String requested = parts[0].trim();
            if (allowedFields.contains(requested)) {
                field = requested;
            }
            if (parts.length > 1) {
                direction = "asc".equalsIgnoreCase(parts[1].trim()) ? Sort.Direction.ASC : Sort.Direction.DESC;
            }
        }
        return PageRequest.of(safePage, safeSize, Sort.by(direction, field));
    }
}

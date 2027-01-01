package com.company.ecommerce.product.dto.response;

import java.util.UUID;

public record CategoryResponse(UUID id, String name, String slug, UUID parentId, int sortOrder, boolean active) {
}

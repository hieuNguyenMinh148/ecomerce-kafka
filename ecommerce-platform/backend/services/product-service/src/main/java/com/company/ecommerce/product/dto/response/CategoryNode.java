package com.company.ecommerce.product.dto.response;

import java.util.List;
import java.util.UUID;

public record CategoryNode(UUID id, String name, String slug, int sortOrder, List<CategoryNode> children) {
}

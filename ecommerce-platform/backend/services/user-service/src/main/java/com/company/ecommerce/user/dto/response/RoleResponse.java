package com.company.ecommerce.user.dto.response;

import java.util.List;

public record RoleResponse(String name, String description, List<String> permissions) {
}

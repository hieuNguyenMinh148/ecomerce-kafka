package com.company.ecommerce.user.dto.request;

import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record UpdateRolesRequest(@NotEmpty Set<String> roles) {
}

package com.company.ecommerce.user.dto.request;

import com.company.ecommerce.user.entity.UserStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStatusRequest(@NotNull UserStatus status) {
}

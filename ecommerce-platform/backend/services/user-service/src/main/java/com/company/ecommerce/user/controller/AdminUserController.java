package com.company.ecommerce.user.controller;

import com.company.ecommerce.common.security.Authz;
import com.company.ecommerce.common.security.SecurityUtils;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.user.dto.request.UpdateRolesRequest;
import com.company.ecommerce.user.dto.request.UpdateStatusRequest;
import com.company.ecommerce.user.dto.response.RoleResponse;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.UserStatus;
import com.company.ecommerce.user.service.AdminUserService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping("/users")
    @PreAuthorize(Authz.CUSTOMER_READ + " or " + Authz.USER_READ)
    public PageResponse<UserResponse> list(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) UserStatus status,
                                           @RequestParam(required = false) String role,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size,
                                           @RequestParam(required = false) String sort) {
        return adminUserService.list(q, status, role, page, size, sort);
    }

    @GetMapping("/users/{id}")
    @PreAuthorize(Authz.CUSTOMER_READ + " or " + Authz.USER_READ)
    public UserResponse get(@PathVariable UUID id) {
        return adminUserService.get(id);
    }

    @PatchMapping("/users/{id}/status")
    @PreAuthorize(Authz.USER_MANAGE)
    public UserResponse updateStatus(@PathVariable UUID id, @Valid @RequestBody UpdateStatusRequest request) {
        return adminUserService.updateStatus(SecurityUtils.requireUserId(), id, request.status());
    }

    @PutMapping("/users/{id}/roles")
    @PreAuthorize(Authz.ROLE_MANAGE)
    public UserResponse updateRoles(@PathVariable UUID id, @Valid @RequestBody UpdateRolesRequest request) {
        return adminUserService.updateRoles(SecurityUtils.requireUserId(), id, request.roles());
    }

    @GetMapping("/roles")
    @PreAuthorize(Authz.USER_READ)
    public List<RoleResponse> roles() {
        return adminUserService.listRoles();
    }
}

package com.company.ecommerce.user.mapper;

import com.company.ecommerce.user.dto.response.RoleResponse;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import org.mapstruct.Mapper;

import java.util.List;
import java.util.Set;

@Mapper(componentModel = "spring")
public interface UserMapper {

    UserResponse toResponse(User user);

    RoleResponse toResponse(Role role);

    default List<String> roleNames(Set<Role> roles) {
        return roles.stream().map(Role::getName).sorted().toList();
    }

    default List<String> sortedPermissions(Set<String> permissions) {
        return permissions.stream().sorted().toList();
    }
}

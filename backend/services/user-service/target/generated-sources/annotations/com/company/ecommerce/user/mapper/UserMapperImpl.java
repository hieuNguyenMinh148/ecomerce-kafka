package com.company.ecommerce.user.mapper;

import com.company.ecommerce.user.dto.response.RoleResponse;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.entity.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:41:18+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class UserMapperImpl implements UserMapper {

    @Override
    public UserResponse toResponse(User user) {
        if ( user == null ) {
            return null;
        }

        UUID id = null;
        String email = null;
        String fullName = null;
        String phone = null;
        UserStatus status = null;
        List<String> roles = null;
        Instant createdAt = null;

        id = user.getId();
        email = user.getEmail();
        fullName = user.getFullName();
        phone = user.getPhone();
        status = user.getStatus();
        roles = roleNames( user.getRoles() );
        createdAt = user.getCreatedAt();

        UserResponse userResponse = new UserResponse( id, email, fullName, phone, status, roles, createdAt );

        return userResponse;
    }

    @Override
    public RoleResponse toResponse(Role role) {
        if ( role == null ) {
            return null;
        }

        String name = null;
        String description = null;
        List<String> permissions = null;

        name = role.getName();
        description = role.getDescription();
        permissions = sortedPermissions( role.getPermissions() );

        RoleResponse roleResponse = new RoleResponse( name, description, permissions );

        return roleResponse;
    }
}

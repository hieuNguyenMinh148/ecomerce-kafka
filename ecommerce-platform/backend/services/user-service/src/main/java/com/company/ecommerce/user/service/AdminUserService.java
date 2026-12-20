package com.company.ecommerce.user.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.Like;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.user.dto.response.RoleResponse;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.Role;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.entity.UserStatus;
import com.company.ecommerce.user.mapper.UserMapper;
import com.company.ecommerce.user.repository.RefreshTokenRepository;
import com.company.ecommerce.user.repository.RoleRepository;
import com.company.ecommerce.user.repository.UserRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AdminUserService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "email", "fullName");

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final UserMapper mapper;

    public AdminUserService(UserRepository users,
                            RoleRepository roles,
                            RefreshTokenRepository refreshTokens,
                            UserMapper mapper) {
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(String query, UserStatus status, String role,
                                           int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        return PageResponse.of(users.findAll(filter(query, status, role), pageable).map(mapper::toResponse));
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return mapper.toResponse(find(id));
    }

    @Transactional
    public UserResponse updateStatus(UUID actorId, UUID id, UserStatus status) {
        if (actorId.equals(id)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "You cannot change your own status");
        }
        User user = find(id);
        user.setStatus(status);
        if (status != UserStatus.ACTIVE) {
            refreshTokens.revokeAllForUser(id, Instant.now());
        }
        return mapper.toResponse(user);
    }

    @Transactional
    public UserResponse updateRoles(UUID actorId, UUID id, Set<String> roleNames) {
        if (actorId.equals(id)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "You cannot change your own roles");
        }
        List<Role> found = roles.findByNameIn(roleNames);
        if (found.size() != roleNames.size()) {
            Set<String> missing = new HashSet<>(roleNames);
            found.forEach(r -> missing.remove(r.getName()));
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Unknown roles: " + missing);
        }
        User user = find(id);
        user.getRoles().clear();
        user.getRoles().addAll(found);
        refreshTokens.revokeAllForUser(id, Instant.now());
        return mapper.toResponse(user);
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles() {
        return roles.findAll().stream().map(mapper::toResponse)
                .sorted((a, b) -> a.name().compareTo(b.name())).toList();
    }

    private User find(UUID id) {
        return users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    private static Specification<User> filter(String query, UserStatus status, String role) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = Like.contains(query);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, Like.ESCAPE),
                        cb.like(cb.lower(root.get("fullName")), pattern, Like.ESCAPE)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (role != null && !role.isBlank()) {
                Join<User, Role> join = root.join("roles");
                predicates.add(cb.equal(join.get("name"), role));
                cq.distinct(true);
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}

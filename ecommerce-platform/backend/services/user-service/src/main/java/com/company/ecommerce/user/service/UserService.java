package com.company.ecommerce.user.service;

import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.user.dto.request.ChangePasswordRequest;
import com.company.ecommerce.user.dto.request.UpdateProfileRequest;
import com.company.ecommerce.user.dto.response.UserResponse;
import com.company.ecommerce.user.entity.User;
import com.company.ecommerce.user.mapper.UserMapper;
import com.company.ecommerce.user.repository.RefreshTokenRepository;
import com.company.ecommerce.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper mapper;

    public UserService(UserRepository users,
                       RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder,
                       UserMapper mapper) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(UUID userId) {
        return mapper.toResponse(find(userId));
    }

    @Transactional
    public UserResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = find(userId);
        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone());
        return mapper.toResponse(user);
    }

    /** Changing the password signs the user out everywhere. */
    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = find(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        refreshTokens.revokeAllForUser(userId, Instant.now());
    }

    private User find(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }
}

package com.company.ecommerce.user.controller;

import com.company.ecommerce.user.service.AdminUserService;
import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminUserController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class AdminUserSecurityTest {

    private static final String USER = "/api/admin/users/" + UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean AdminUserService adminUserService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void customerReadCanViewUsersButNotRoles() throws Exception {
        mvc.perform(get("/api/admin/users").with(with("customer:read"))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/roles").with(with("customer:read"))).andExpect(status().isForbidden());
    }

    @Test
    void userManageCannotAssignRoles() throws Exception {
        String body = "{\"roles\":[\"ADMIN\"]}";
        mvc.perform(put(USER + "/roles").with(with("user:manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put(USER + "/roles").with(with("role:manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    @Test
    void changingStatusNeedsUserManage() throws Exception {
        String body = "{\"status\":\"LOCKED\"}";
        mvc.perform(patch(USER + "/status").with(with("user:read"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(patch(USER + "/status").with(with("user:manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }
}

package com.company.ecommerce.orchestrator.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.orchestrator.service.SagaQueryService;
import com.company.ecommerce.orchestrator.service.SagaService;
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

@WebMvcTest(SagaAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class SagaAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean SagaQueryService sagaQueryService;
    @MockitoBean SagaService sagaService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/sagas"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void readPermissionCannotDecide() throws Exception {
        mvc.perform(get("/api/admin/sagas").with(with("order:read:any")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/sagas/orders/" + UUID.randomUUID() + "/cancel").with(with("order:read:any")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/sagas/orders/" + UUID.randomUUID() + "/retry-shipment").with(with("order:read:any")))
                .andExpect(status().isForbidden());
    }

    @Test
    void orderUpdateCanDecide() throws Exception {
        mvc.perform(post("/api/admin/sagas/orders/" + UUID.randomUUID() + "/cancel").with(with("order:update")))
                .andExpect(status().isAccepted());
        mvc.perform(post("/api/admin/sagas/orders/" + UUID.randomUUID() + "/retry-shipment").with(with("order:update")))
                .andExpect(status().isAccepted());
    }
}

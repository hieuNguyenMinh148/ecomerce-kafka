package com.company.ecommerce.shipping.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.shipping.service.ShipmentQueryService;
import com.company.ecommerce.shipping.service.ShipmentService;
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

@WebMvcTest(ShipmentAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class ShipmentAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean ShipmentQueryService shipmentQueryService;
    @MockitoBean ShipmentService shipmentService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/shipments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void readPermissionCannotChangeStatus() throws Exception {
        mvc.perform(get("/api/admin/shipments").with(with("shipping:read")))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/admin/shipments/" + UUID.randomUUID() + "/status").with(with("shipping:read"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CREATED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/shipments/" + UUID.randomUUID() + "/status").with(with("shipping:update"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CREATED\"}"))
                .andExpect(status().isOk());
    }
}

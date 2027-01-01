package com.company.ecommerce.inventory.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.inventory.service.StockQueryService;
import com.company.ecommerce.inventory.service.InventoryService;
import com.company.ecommerce.inventory.mapper.InventoryMapper;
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

@WebMvcTest(InventoryAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class InventoryAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean StockQueryService stockQueryService;
    @MockitoBean InventoryService inventoryService;
    @MockitoBean InventoryMapper inventoryMapper;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/inventory"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void readPermissionCannotAdjustStock() throws Exception {
        mvc.perform(get("/api/admin/inventory").with(with("inventory:read")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/inventory/" + UUID.randomUUID() + "/adjust").with(with("inventory:read"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":5,\"reason\":\"restock\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/inventory/" + UUID.randomUUID() + "/adjust").with(with("inventory:adjust"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":5,\"reason\":\"restock\"}"))
                .andExpect(status().isOk());
    }
}

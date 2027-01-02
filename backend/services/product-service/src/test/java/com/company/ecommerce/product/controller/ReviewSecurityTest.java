package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.product.repository.ReviewRepository;
import com.company.ecommerce.product.service.ProductService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ReviewController.class, ReviewAdminController.class})
@Import(ResourceServerSecurityAutoConfiguration.class)
class ReviewSecurityTest {

    private static final UUID PRODUCT = UUID.randomUUID();
    private static final String MINE = "/api/products/" + PRODUCT + "/reviews/mine";

    @Autowired MockMvc mvc;
    @MockitoBean ReviewRepository reviews;
    @MockitoBean ProductService productService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor shopper(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }

    @Test
    void anonymousCanReadButNotUseMine() throws Exception {
        mvc.perform(get("/api/products/" + PRODUCT + "/reviews")).andExpect(status().isOk());
        mvc.perform(get(MINE)).andExpect(status().isUnauthorized());
        mvc.perform(put(MINE).contentType(MediaType.APPLICATION_JSON).content("{\"rating\":5}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(MINE)).andExpect(status().isUnauthorized());
    }

    @Test
    void theReviewerIsTakenFromTheToken() throws Exception {
        UUID userId = UUID.randomUUID();

        mvc.perform(put(MINE).with(shopper(userId)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":4,\"comment\":\"  good  \"}"))
                .andExpect(status().isOk());

        verify(reviews).save(PRODUCT, userId, 4, "good");
    }

    @Test
    void ratingOutsideOneToFiveIsRejected() throws Exception {
        for (String body : new String[]{"{\"rating\":0}", "{\"rating\":6}", "{}"}) {
            mvc.perform(put(MINE).with(shopper(UUID.randomUUID()))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(reviews);
    }

    @Test
    void moderationNeedsProductWrite() throws Exception {
        mvc.perform(get("/api/admin/products/reviews").with(shopper(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reviews);

        mvc.perform(get("/api/admin/products/reviews").with(jwt()
                        .jwt(token -> token.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("product:write"))))
                .andExpect(status().isOk());
        verify(reviews).findAll(any(), anyInt(), anyInt());
    }
}

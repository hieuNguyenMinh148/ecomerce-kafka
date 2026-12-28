package com.company.ecommerce.orchestrator;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guard against a new admin endpoint without a permission check: URL security only requires a valid token, so a
 * missing @PreAuthorize would open the endpoint to every customer who calls the service directly.
 */
class AdminEndpointAuthorizationTest {

    @Test
    void everyAdminEndpointRequiresAPermission() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> adminEndpoints = new ArrayList<>();
        List<String> unprotected = new ArrayList<>();

        for (var definition : scanner.findCandidateComponents("com.company.ecommerce.orchestrator")) {
            Class<?> controller = Class.forName(definition.getBeanClassName());
            String base = path(AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null || !(base + path(mapping)).startsWith("/api/admin")) {
                    continue;
                }
                String name = controller.getSimpleName() + "#" + method.getName();
                adminEndpoints.add(name);
                if (!AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class)
                        && !AnnotatedElementUtils.hasAnnotation(controller, PreAuthorize.class)) {
                    unprotected.add(name);
                }
            }
        }

        assertThat(adminEndpoints).isNotEmpty();
        assertThat(unprotected).isEmpty();
    }

    private static String path(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? "" : mapping.path()[0];
    }
}

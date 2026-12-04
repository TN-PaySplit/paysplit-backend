package com.paysplit.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.common.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SystemHealthController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SystemHealthControllerTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void systemHealthEndpointIsPublicAndReturnsUp() throws Exception {
        mockMvc.perform(get("/api/v1/system/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("paysplit-backend"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void protectedApiRoutesRejectUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/api/v1/protected-check")).andExpect(status().isForbidden());
    }
}

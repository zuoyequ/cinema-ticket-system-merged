package com.fuwuwaibao;

import com.fuwuwaibao.config.TicketSecurityConfig;
import com.fuwuwaibao.service.TicketAccessTokens;
import com.fuwuwaibao.service.TicketOrderService;
import com.fuwuwaibao.webcontroller.TicketOrderController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TicketOrderController.class)
@Import(TicketSecurityConfig.class)
class TicketSecurityTest {
    @Autowired MockMvc http;
    @MockBean TicketOrderService tickets;
    @MockBean TicketAccessTokens tokens;

    @Test
    void missingOrInvalidBearerCannotReachTicketService() throws Exception {
        http.perform(get("/ticket_orders")).andExpect(status().isUnauthorized());
        http.perform(get("/ticket_notifications").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        http.perform(post("/ticket_orders").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(tickets);
    }

    @Test
    void usesAuthenticatedAccountAndRejectsForgedIdentity() throws Exception {
        when(tokens.find("valid")).thenReturn(Optional.of(new TicketAccessTokens.Account(2, 1)));
        when(tickets.orders(2, 1)).thenReturn(List.of());
        http.perform(get("/ticket_orders").header("Authorization", "Bearer valid")).andExpect(status().isOk());
        http.perform(get("/ticket_orders?id=3&type=1").header("Authorization", "Bearer valid"))
                .andExpect(status().isForbidden());
        http.perform(post("/ticket_orders").header("Authorization", "Bearer valid")
                        .contentType("application/json").content("{\"userId\":3,\"userType\":1}"))
                .andExpect(status().isForbidden());
        verify(tickets).orders(2, 1);
        verifyNoMoreInteractions(tickets);
    }
}

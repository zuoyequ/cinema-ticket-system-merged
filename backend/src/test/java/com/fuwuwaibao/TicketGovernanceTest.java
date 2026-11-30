package com.fuwuwaibao;

import com.alibaba.csp.sentinel.annotation.aspectj.SentinelResourceAspect;
import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.fuwuwaibao.config.SentinelFlowProperties;
import com.fuwuwaibao.config.SentinelRuleInitializer;
import com.fuwuwaibao.service.TicketAccessTokens.Account;
import com.fuwuwaibao.service.TicketOrderService;
import com.fuwuwaibao.webcontroller.TicketOrderController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TicketGovernanceTest {
    private TicketOrderService tickets;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        FlowRuleManager.loadRules(List.of());
        tickets = mock(TicketOrderService.class);
        AspectJProxyFactory factory = new AspectJProxyFactory(new TicketOrderController(tickets));
        factory.setProxyTargetClass(true);
        factory.addAspect(new SentinelResourceAspect());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(new Account(2, 1), null, List.of()));
        SecurityContextHolder.setContext(context);
        mvc = MockMvcBuilders.standaloneSetup((TicketOrderController) factory.getProxy())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    @AfterEach
    void clearRules() {
        FlowRuleManager.loadRules(List.of());
        SecurityContextHolder.clearContext();
    }

    @Test
    void blockedSeatsReturn429InsteadOfAnInvalidSeatArray() throws Exception {
        block("ticketSeats");
        mvc.perform(get("/ticket_seats").param("showId", "1"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.message").isString());
        verifyNoInteractions(tickets);
    }

    @Test
    void blockedBookingNeverSubmitsTheOrder() throws Exception {
        block("ticketOrder");
        mvc.perform(post("/ticket_orders").contentType("application/json")
                .content("{\"userId\":2,\"userType\":1,\"showId\":1,\"seatIds\":[1],\"requestId\":\"test-request-01\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.message").isString());
        verifyNoInteractions(tickets);
    }

    @Test
    void businessErrorsKeepTheirOriginalStatusAndMessage() throws Exception {
        when(tickets.seats(999)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "场次不存在"));
        mvc.perform(get("/ticket_seats").param("showId", "999"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("场次不存在"));
        when(tickets.book(2, 1, 1, List.of(1), "test-request-01"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "座位已被预订"));
        mvc.perform(post("/ticket_orders").contentType("application/json")
                .content("{\"userId\":2,\"userType\":1,\"showId\":1,\"seatIds\":[1],\"requestId\":\"test-request-01\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("座位已被预订"));
    }

    @Test
    void defaultThresholdsAreLoadedAndUpdatesPreserveUnrelatedRules() {
        SentinelFlowProperties properties = new SentinelFlowProperties();
        SentinelRuleInitializer initializer = new SentinelRuleInitializer(properties);
        FlowRule other = new FlowRule("other");
        other.setCount(5);
        FlowRuleManager.loadRules(List.of(other));
        initializer.initialize();
        assertThat(threshold("ticketOrder")).isEqualTo(20);
        assertThat(threshold("ticketSeats")).isEqualTo(120);
        properties.setTicketOrderFlowQps(3);
        initializer.refresh();
        assertThat(threshold("ticketOrder")).isEqualTo(3);
        assertThat(threshold("other")).isEqualTo(5);
        assertThat(FlowRuleManager.getRules()).hasSize(3);
    }

    private double threshold(String resource) {
        return FlowRuleManager.getRules().stream().filter(rule -> resource.equals(rule.getResource()))
                .findFirst().orElseThrow().getCount();
    }

    private void block(String resource) {
        FlowRule rule = new FlowRule(resource);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(0);
        FlowRuleManager.loadRules(List.of(rule));
    }
}

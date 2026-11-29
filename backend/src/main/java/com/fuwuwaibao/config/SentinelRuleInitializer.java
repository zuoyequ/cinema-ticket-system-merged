package com.fuwuwaibao.config;

import com.alibaba.csp.sentinel.slots.block.RuleConstant;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import jakarta.annotation.PostConstruct;
import org.springframework.cloud.context.scope.refresh.RefreshScopeRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Loads defaults at startup and reapplies thresholds after Nacos refreshes the properties. */
@Component
public class SentinelRuleInitializer {
    private final SentinelFlowProperties properties;

    public SentinelRuleInitializer(SentinelFlowProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void initialize() {
        refresh();
    }

    @EventListener(RefreshScopeRefreshedEvent.class)
    public synchronized void refresh() {
        List<FlowRule> rules = new ArrayList<>(FlowRuleManager.getRules());
        rules.removeIf(rule -> "ticketOrder".equals(rule.getResource()) || "ticketSeats".equals(rule.getResource()));
        rules.add(rule("ticketOrder", properties.getTicketOrderFlowQps()));
        rules.add(rule("ticketSeats", properties.getTicketSeatFlowQps()));
        FlowRuleManager.loadRules(rules);
    }

    private FlowRule rule(String resource, int qps) {
        FlowRule rule = new FlowRule(resource);
        rule.setGrade(RuleConstant.FLOW_GRADE_QPS);
        rule.setCount(Math.max(0, qps));
        return rule;
    }
}

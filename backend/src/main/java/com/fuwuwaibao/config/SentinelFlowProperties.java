package com.fuwuwaibao.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * 动态治理配置：可在 Nacos 的 fuwuwaibao.properties 中修改
 * cinema.sentinel.ticket-order-flow-qps / ticket-seat-flow-qps，
 * {@link RefreshScope} 会在配置刷新后重新生效，无需重启后端。
 */
@Component
@ConfigurationProperties(prefix = "cinema.sentinel")
@RefreshScope
public class SentinelFlowProperties {
    private int ticketOrderFlowQps = 20;
    private int ticketSeatFlowQps = 120;

    public int getTicketOrderFlowQps() {
        return ticketOrderFlowQps;
    }

    public void setTicketOrderFlowQps(int ticketOrderFlowQps) {
        this.ticketOrderFlowQps = ticketOrderFlowQps;
    }

    public int getTicketSeatFlowQps() {
        return ticketSeatFlowQps;
    }

    public void setTicketSeatFlowQps(int ticketSeatFlowQps) {
        this.ticketSeatFlowQps = ticketSeatFlowQps;
    }

    /**
     * 显式注册 Sentinel 注解切面，确保 @SentinelResource 生效。
     * starter 的自动配置用 @ConditionalOnMissingBean，这里定义不会产生重复 Bean。
     */
    @org.springframework.context.annotation.Configuration
    static class SentinelAspectConfig {

        @org.springframework.context.annotation.Bean
        public com.alibaba.csp.sentinel.annotation.aspectj.SentinelResourceAspect sentinelResourceAspect() {
            return new com.alibaba.csp.sentinel.annotation.aspectj.SentinelResourceAspect();
        }
    }
}

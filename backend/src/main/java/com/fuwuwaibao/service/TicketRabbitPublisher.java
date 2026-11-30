package com.fuwuwaibao.service;

import com.fuwuwaibao.config.TicketRabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@ConditionalOnProperty(name = "cinema.ticket-rabbit.enabled", havingValue = "true")
public class TicketRabbitPublisher {
    private static final Logger log = LoggerFactory.getLogger(TicketRabbitPublisher.class);
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;

    public TicketRabbitPublisher(JdbcTemplate jdbc, RabbitTemplate rabbit) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPending() {
        for (Long orderId : jdbc.queryForList(
                "SELECT order_id FROM ticket_event_outbox WHERE sent_at IS NULL " +
                        "ORDER BY order_id LIMIT 10 FOR UPDATE SKIP LOCKED", Long.class)) {
            try {
                // 每次发送采用独立的确认 ID。业务去重键始终是订单号。
                var correlation = new CorrelationData(UUID.randomUUID().toString());
                rabbit.convertAndSend(TicketRabbitConfig.EXCHANGE, TicketRabbitConfig.ROUTING_KEY, orderId.toString(), correlation);
                var confirm = correlation.getFuture().get(3, TimeUnit.SECONDS);
                if (!confirm.isAck() || correlation.getReturned() != null) {
                    throw new IllegalStateException("RabbitMQ 未确认或消息未路由");
                }
                jdbc.update("UPDATE ticket_event_outbox SET sent_at=CURRENT_TIMESTAMP WHERE order_id=?", orderId);
                log.info("ticket_message_published orderId={}", orderId);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("ticket_message_pending orderId={} error={}", orderId, e.getClass().getSimpleName());
                return;
            }
        }
    }
}

package com.fuwuwaibao.service;

import com.fuwuwaibao.config.TicketRabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "cinema.ticket-rabbit.enabled", havingValue = "true")
public class TicketRabbitConsumer {
    private static final Logger log = LoggerFactory.getLogger(TicketRabbitConsumer.class);
    private final JdbcTemplate jdbc;

    public TicketRabbitConsumer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @RabbitListener(queues = TicketRabbitConfig.QUEUE)
    public void consume(String payload) {
        long orderId = Long.parseLong(payload);
        // 主键确保重复投递只保留一条通知。写入失败则抛出异常，监听容器负责重试。
        jdbc.update("INSERT INTO ticket_order_notification(order_id) VALUES (?) " +
                "ON DUPLICATE KEY UPDATE order_id=ticket_order_notification.order_id", orderId);
        log.info("ticket_notification_saved orderId={}", orderId);
    }
}

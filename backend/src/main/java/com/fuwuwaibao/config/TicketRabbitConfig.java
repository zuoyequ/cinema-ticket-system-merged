package com.fuwuwaibao.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "cinema.ticket-rabbit.enabled", havingValue = "true")
public class TicketRabbitConfig {
    public static final String EXCHANGE = "cinema.ticket";
    public static final String ROUTING_KEY = "ticket.booked";
    public static final String QUEUE = "cinema.ticket.notifications";
    private static final String DEAD_EXCHANGE = "cinema.ticket.dead";
    private static final String DEAD_QUEUE = QUEUE + ".failed";

    @Bean
    Declarables ticketRabbitTopology() {
        var exchange = new DirectExchange(EXCHANGE);
        var deadExchange = new DirectExchange(DEAD_EXCHANGE);
        var queue = QueueBuilder.durable(QUEUE).deadLetterExchange(DEAD_EXCHANGE)
                .deadLetterRoutingKey(ROUTING_KEY).build();
        var deadQueue = new Queue(DEAD_QUEUE, true);
        return new Declarables(exchange, deadExchange, queue, deadQueue,
                BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY),
                BindingBuilder.bind(deadQueue).to(deadExchange).with(ROUTING_KEY));
    }
}

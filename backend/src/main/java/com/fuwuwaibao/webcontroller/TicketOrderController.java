package com.fuwuwaibao.webcontroller;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.fuwuwaibao.service.TicketOrderService;
import com.fuwuwaibao.service.TicketAccessTokens.Account;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
public class TicketOrderController {
    private static final Logger log = LoggerFactory.getLogger(TicketOrderController.class);
    private final TicketOrderService tickets;
    public TicketOrderController(TicketOrderService tickets) { this.tickets = tickets; }

    public record BookingRequest(Integer userId, Integer userType, int showId, List<Integer> seatIds, String requestId) {}

    @GetMapping("/ticket_show")
    public Map<String, Object> show(@RequestParam int id) { return tickets.show(id); }

    @GetMapping("/ticket_seats")
    @SentinelResource(value = "ticketSeats", blockHandler = "handleSeatsBlock")
    public List<Map<String, Object>> seats(@RequestParam int showId) {
        return tickets.seats(showId);
    }

    public List<Map<String, Object>> handleSeatsBlock(int showId, BlockException ex) {
        throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "选座请求过于频繁，已被限流，请稍后重试");
    }

    @PostMapping("/ticket_orders")
    @SentinelResource(value = "ticketOrder", blockHandler = "handleBookBlock")
    public Map<String, Object> book(@AuthenticationPrincipal Account account, @RequestBody BookingRequest request) {
        verifyOwner(account, request.userId(), request.userType());
        Map<String, Object> order = tickets.book(account.id(), account.type(), request.showId(), request.seatIds(), request.requestId());
        log.info("ticket_booking_succeeded orderId={} accountId={} accountType={}", order.get("id"), account.id(), account.type());
        return order;
    }

    public Map<String, Object> handleBookBlock(Account account, BookingRequest request, BlockException ex) {
        throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "购票请求过于频繁，已被 Sentinel 限流，请稍后重试");
    }

    @GetMapping("/ticket_orders")
    public List<Map<String, Object>> orders(@AuthenticationPrincipal Account account, @RequestParam(required = false) Integer id,
                                            @RequestParam(required = false) Integer type) {
        verifyOwner(account, id, type);
        return tickets.orders(account.id(), account.type());
    }

    @GetMapping("/ticket_notifications")
    public List<Map<String, Object>> notifications(@AuthenticationPrincipal Account account) {
        return tickets.notifications(account.id(), account.type());
    }

    private void verifyOwner(Account account, Integer id, Integer type) {
        if ((id != null && id != account.id()) || (type != null && type != account.type())) {
            log.warn("ticket_access_denied accountId={} accountType={}", account.id(), account.type());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只能操作当前登录账号的影票订单");
        }
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason() == null ? "购票失败" : error.getReason()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException error) {
        return ResponseEntity.status(409).body(Map.of("message", "座位或订单已被提交，请刷新订单或重新选座"));
    }
}

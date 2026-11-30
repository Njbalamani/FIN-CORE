package com.fincore.web;

import com.fincore.domain.Notification;
import com.fincore.service.AuthService;
import com.fincore.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService notificationService;
    private final AuthService authService;

    @GetMapping
    public List<Notification> list() {
        return notificationService.list(authService.currentUser().getId());
    }

    @PostMapping("/{id}/read")
    public Map<String, Object> markRead(@PathVariable java.util.UUID id) {
        notificationService.markRead(id, authService.currentUser().getId());
        return Map.of("status", "READ");
    }
}

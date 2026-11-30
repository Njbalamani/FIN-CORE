package com.fincore.web;

import com.fincore.dto.PaymentRequest;
import com.fincore.dto.PaymentResponse;
import com.fincore.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService paymentService;

    @PostMapping
    public PaymentResponse initiate(@Valid @RequestBody PaymentRequest request) {
        return paymentService.initiate(request);
    }

    @GetMapping("/recent")
    public List<PaymentResponse> recent() {
        return paymentService.recent();
    }

    @GetMapping("/{reference}")
    public PaymentResponse get(@PathVariable String reference) {
        return paymentService.get(reference);
    }
}

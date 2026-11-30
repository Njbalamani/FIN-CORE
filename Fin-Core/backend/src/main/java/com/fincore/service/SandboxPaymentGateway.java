package com.fincore.service;

import com.fincore.domain.Payment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class SandboxPaymentGateway implements PaymentGateway {
    private final BigDecimal failureRate;

    public SandboxPaymentGateway(@Value("${fincore.payment.sandbox-failure-rate:0}") BigDecimal failureRate) {
        this.failureRate = failureRate;
    }

    @Override
    public PaymentResult process(Payment payment) {
        if (payment.getIdempotencyKey().toLowerCase().contains("fail")) {
            return new PaymentResult(false, null, "SANDBOX_DECLINED: key requested a simulated decline");
        }
        int bucket = Math.abs(payment.getReference().hashCode() % 10000);
        int threshold = failureRate.multiply(BigDecimal.valueOf(10000)).intValue();
        if (bucket < threshold) {
            return new PaymentResult(false, null, "SANDBOX_DECLINED: simulated provider failure");
        }
        return new PaymentResult(true, "SANDBOX-" + payment.getReference(), null);
    }
}

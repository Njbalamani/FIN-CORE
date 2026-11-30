package com.fincore.service;

import com.fincore.domain.Payment;
import com.fincore.domain.PaymentMethod;

public interface PaymentGateway {
    PaymentResult process(Payment payment);

    record PaymentResult(boolean success, String providerReference, String failureReason) {
    }
}

package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.PaymentRequest;
import com.fincore.dto.PaymentResponse;
import com.fincore.dto.TransactionResponse;
import com.fincore.repository.FinancialTransactionRepository;
import com.fincore.repository.PaymentRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {
    private final PaymentRepository paymentRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final TransactionService transactionService;
    private final PaymentGateway paymentGateway;
    private final ReferenceGenerator referenceGenerator;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AuthService authService;

    @Transactional
    public PaymentResponse initiate(PaymentRequest request) {
        User initiator = authService.currentUser();
        var existing = paymentRepository.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) {
            Payment payment = existing.get();
            if (initiator.getRole() == Role.CUSTOMER && !isInitiatedBy(payment, initiator.getId())) {
                throw FinanceException.conflict("Idempotency key is already in use");
            }
            validateSameRequest(payment, request);
            return toResponse(payment);
        }

        TransactionResponse transaction = transactionService.execute(TransactionType.PAYMENT,
                request.sourceAccountNumber(), request.targetAccountNumber(), request.amount(),
                request.idempotencyKey(), request.description(), "PAYMENT", initiator);

        FinancialTransaction linkedTransaction = transactionRepository.findByReference(transaction.reference())
                .orElseThrow(() -> FinanceException.notFound("Linked transaction not found"));
        Payment payment = paymentRepository.save(Payment.builder()
                .reference(referenceGenerator.next("PAY"))
                .transaction(linkedTransaction)
                .amount(MoneyUtil.money(request.amount()))
                .currency(linkedTransaction.getCurrency())
                .method(request.method())
                .status(PaymentStatus.INITIATED)
                .provider("SANDBOX_PROVIDER")
                .idempotencyKey(request.idempotencyKey())
                .initiatedBy(initiator)
                .build());

        payment.setStatus(PaymentStatus.PROCESSING);
        paymentRepository.save(payment);
        PaymentGateway.PaymentResult result = paymentGateway.process(payment);
        if (result.success()) {
            payment.setStatus(PaymentStatus.COMPLETED);
            payment.setProviderReference(result.providerReference());
            auditService.record("PAYMENT_COMPLETED", "Payment", payment.getId().toString(),
                    payment.getReference() + " amount=" + payment.getAmount());
            notificationService.notify(initiator, NotificationType.PAYMENT_STATUS,
                    "Payment " + payment.getReference() + " completed",
                    "Sandbox payment of " + payment.getAmount() + " " + payment.getCurrency() + " completed.",
                    payment.getReference(), NotificationChannel.BOTH);
        } else {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailureReason(result.failureReason());
            transactionService.reverse(transaction.reference(), "Payment provider declined: " + result.failureReason());
            auditService.record("PAYMENT_FAILED", "Payment", payment.getId().toString(), result.failureReason(), "FAILED");
            notificationService.notify(initiator, NotificationType.PAYMENT_STATUS,
                    "Payment " + payment.getReference() + " failed",
                    "Sandbox payment was declined and the ledger entry was reversed. No funds were moved.",
                    payment.getReference(), NotificationChannel.BOTH);
        }
        return toResponse(paymentRepository.save(payment));
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(String reference) {
        Payment payment = paymentRepository.findByReference(reference)
                .orElseThrow(() -> FinanceException.notFound("Payment not found"));
        User user = authService.currentUser();
        if (user.getRole() == Role.CUSTOMER && !isInitiatedBy(payment, user.getId())) {
            throw FinanceException.forbidden("Customers may only view their own payments");
        }
        return toResponse(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> recent() {
        User user = authService.currentUser();
        if (user.getRole() == Role.CUSTOMER) {
            return paymentRepository.findTop50ByInitiatedByIdOrderByCreatedAtDesc(user.getId()).stream()
                    .map(this::toResponse).toList();
        }
        return paymentRepository.findTop50ByOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    private boolean isInitiatedBy(Payment payment, UUID userId) {
        return payment.getInitiatedBy() != null && payment.getInitiatedBy().getId().equals(userId);
    }

    private void validateSameRequest(Payment payment, PaymentRequest request) {
        FinancialTransaction transaction = payment.getTransaction();
        String sourceNumber = transaction.getSourceAccount() == null ? null
                : transaction.getSourceAccount().getAccountNumber();
        String targetNumber = transaction.getTargetAccount() == null ? null
                : transaction.getTargetAccount().getAccountNumber();
        if (payment.getMethod() != request.method()
                || payment.getAmount().compareTo(MoneyUtil.money(request.amount())) != 0
                || !java.util.Objects.equals(sourceNumber, request.sourceAccountNumber())
                || !java.util.Objects.equals(targetNumber, request.targetAccountNumber())) {
            throw FinanceException.conflict("Idempotency key was already used for a different request");
        }
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getReference(), payment.getStatus().name(),
                payment.getMethod().name(), payment.getAmount(), payment.getCurrency(), payment.getProvider(),
                payment.getProviderReference(), payment.getFailureReason(), payment.getTransaction().getReference(),
                payment.getCreatedAt());
    }
}

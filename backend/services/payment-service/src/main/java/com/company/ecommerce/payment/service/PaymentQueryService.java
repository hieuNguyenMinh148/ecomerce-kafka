package com.company.ecommerce.payment.service;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.web.PageRequests;
import com.company.ecommerce.common.web.PageResponse;
import com.company.ecommerce.payment.dto.response.PaymentDetailResponse;
import com.company.ecommerce.payment.dto.response.PaymentResponse;
import com.company.ecommerce.payment.dto.response.PaymentSummaryResponse;
import com.company.ecommerce.payment.dto.response.ReconciliationResponse;
import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentStatus;
import com.company.ecommerce.payment.mapper.PaymentMapper;
import com.company.ecommerce.payment.repository.PaymentRepository;
import com.company.ecommerce.payment.repository.PaymentTransactionRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PaymentQueryService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "amount", "status");

    private final PaymentRepository payments;
    private final PaymentTransactionRepository transactions;
    private final PaymentMapper mapper;

    public PaymentQueryService(PaymentRepository payments,
                               PaymentTransactionRepository transactions,
                               PaymentMapper mapper) {
        this.payments = payments;
        this.transactions = transactions;
        this.mapper = mapper;
    }

    public PageResponse<PaymentResponse> list(PaymentStatus status, UUID orderId, UUID userId,
                                              Instant from, Instant to, int page, int size, String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        Specification<Payment> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (orderId != null) {
                predicates.add(cb.equal(root.get("orderId"), orderId));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("userId"), userId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.<Instant>get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return PageResponse.of(payments.findAll(spec, pageable).map(mapper::toResponse));
    }

    public PaymentDetailResponse get(UUID paymentId) {
        return detail(payments.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId)));
    }

    public PaymentDetailResponse getByOrder(UUID orderId) {
        return detail(payments.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment for order", orderId)));
    }

    /** A customer only sees their own payment; someone else's order id answers 404. */
    public PaymentSummaryResponse getForUser(UUID userId, UUID orderId) {
        return payments.findByOrderId(orderId)
                .filter(payment -> payment.getUserId().equals(userId))
                .map(mapper::toSummary)
                .orElseThrow(() -> new ResourceNotFoundException("Payment for order", orderId));
    }

    public ReconciliationResponse reconciliation(Instant from, Instant to) {
        List<ReconciliationResponse.StatusTotal> totals = payments.totalsByStatus(from, to).stream()
                .map(row -> new ReconciliationResponse.StatusTotal((PaymentStatus) row[0],
                        ((Number) row[1]).longValue(), (BigDecimal) row[2]))
                .toList();
        return new ReconciliationResponse(from, to, totals);
    }

    private PaymentDetailResponse detail(Payment payment) {
        return new PaymentDetailResponse(mapper.toResponse(payment),
                transactions.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId()).stream()
                        .map(mapper::toResponse).toList());
    }
}

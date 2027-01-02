package com.company.ecommerce.payment.dto.response;

import java.util.List;

public record PaymentDetailResponse(PaymentResponse payment, List<TransactionResponse> transactions) {
}

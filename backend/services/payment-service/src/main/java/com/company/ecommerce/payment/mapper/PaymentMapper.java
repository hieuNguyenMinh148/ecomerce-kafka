package com.company.ecommerce.payment.mapper;

import com.company.ecommerce.payment.dto.response.PaymentResponse;
import com.company.ecommerce.payment.dto.response.PaymentSummaryResponse;
import com.company.ecommerce.payment.dto.response.TransactionResponse;
import com.company.ecommerce.payment.entity.Payment;
import com.company.ecommerce.payment.entity.PaymentTransaction;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PaymentMapper {

    PaymentResponse toResponse(Payment payment);

    PaymentSummaryResponse toSummary(Payment payment);

    TransactionResponse toResponse(PaymentTransaction transaction);
}

package com.example.withdog.subscription.application.dto;

import com.example.withdog.subscription.domain.Store;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VerifyPurchaseRequest(
        @NotNull(message = "스토어는 필수입니다.")
        Store store,

        @NotBlank(message = "상품 ID는 필수입니다.")
        @Size(max = 255, message = "상품 ID가 너무 깁니다.")
        String productId,

        // 구글: 결제 후 받은 purchaseToken, 애플: 거래의 transactionId
        @NotBlank(message = "구매 토큰은 필수입니다.")
        @Size(max = 4000, message = "구매 토큰이 너무 깁니다.")
        String purchaseToken
) {
}

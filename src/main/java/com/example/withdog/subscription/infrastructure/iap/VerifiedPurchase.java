package com.example.withdog.subscription.infrastructure.iap;

import java.time.Instant;

//스토어 서버가 확인해 준 구독 구매 정보
public record VerifiedPurchase(
        String transactionId, // 구매를 식별하는 값 (구글: purchaseToken, 애플: originalTransactionId)
        String productId,
        Instant expiresAt,
        boolean acknowledgementPending // 구글 전용: 아직 구매 확인(acknowledge)이 안 된 구매
) {
}

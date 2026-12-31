package com.example.withdog.subscription.infrastructure.iap;

import java.time.Instant;

//스토어에서 조회한 구독의 현재 상태 (알림을 받은 뒤 다시 조회한 결과)
public record StorePurchaseStatus(
        String productId,
        Instant expiresAt,
        boolean entitled // 지금 이용 권한이 있는지 (환불/만료/결제 실패면 false)
) {
}

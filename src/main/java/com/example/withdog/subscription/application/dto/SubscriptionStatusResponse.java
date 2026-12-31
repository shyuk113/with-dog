package com.example.withdog.subscription.application.dto;

import java.time.LocalDateTime;

public record SubscriptionStatusResponse(
        boolean premium,
        LocalDateTime premiumExpiresAt, // 구독 이력이 없으면 null
        int freeMonthlyScanLimit,
        int usedScansThisMonth,
        Integer remainingFreeScans // 구독 중에는 횟수 제한이 없으므로 null
) {
}

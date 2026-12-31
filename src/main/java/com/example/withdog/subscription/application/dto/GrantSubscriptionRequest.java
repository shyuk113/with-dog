package com.example.withdog.subscription.application.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record GrantSubscriptionRequest(
        @NotNull(message = "구독 일수는 필수입니다.")
        @Min(value = 1, message = "구독 일수는 1일 이상이어야 합니다.")
        @Max(value = 366, message = "구독 일수는 한 번에 366일을 넘을 수 없습니다.")
        Integer days
) {
}

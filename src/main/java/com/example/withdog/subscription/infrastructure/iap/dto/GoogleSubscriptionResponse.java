package com.example.withdog.subscription.infrastructure.iap.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

//Google Play Developer API purchases.subscriptionsv2.get 응답 (SubscriptionPurchaseV2) 중 사용하는 필드
@JsonIgnoreProperties(ignoreUnknown = true)
public record GoogleSubscriptionResponse(
        String subscriptionState,
        String acknowledgementState,
        List<LineItem> lineItems
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LineItem(
            String productId,
            String expiryTime // RFC 3339 (예: 2027-01-30T03:00:00.123Z)
    ) {}
}

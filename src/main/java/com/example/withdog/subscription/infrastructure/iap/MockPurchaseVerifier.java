package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.domain.Store;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

//로컬 개발/테스트용. 스토어를 호출하지 않고 토큰의 접두어로 결과를 정한다
//  invalid...: 존재하지 않는 구매 / expired...: 만료된 구독 / 그 외: 30일 남은 유효한 구독
@Component
@Profile("local")
public class MockPurchaseVerifier implements PurchaseVerifier {

    @Override
    public VerifiedPurchase verify(Store store, String productId, String purchaseToken) {
        if (purchaseToken.startsWith("invalid")) {
            throw new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED);
        }
        Instant now = Instant.now();
        Instant expiresAt = purchaseToken.startsWith("expired") ? now.minus(Duration.ofDays(1)) : now.plus(Duration.ofDays(30));
        return new VerifiedPurchase(purchaseToken, productId, expiresAt, false);
    }

    @Override
    public void acknowledge(Store store, String productId, String purchaseToken) {
        //Mock에서는 할 일이 없다
    }
}

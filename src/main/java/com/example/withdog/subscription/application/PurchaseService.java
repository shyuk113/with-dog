package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.application.dto.VerifyPurchaseRequest;
import com.example.withdog.subscription.infrastructure.iap.PurchaseVerifier;
import com.example.withdog.subscription.infrastructure.iap.VerifiedPurchase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class PurchaseService {

    private final PurchaseVerifier purchaseVerifier;
    private final SubscriptionService subscriptionService;
    private final Set<String> subscriptionProductIds;

    public PurchaseService(PurchaseVerifier purchaseVerifier,
                           SubscriptionService subscriptionService,
                           @Value("${iap.subscription-product-ids:}") Set<String> subscriptionProductIds) {
        this.purchaseVerifier = purchaseVerifier;
        this.subscriptionService = subscriptionService;
        this.subscriptionProductIds = subscriptionProductIds;
    }

    //앱에서 결제(또는 자동 갱신/구매 복원) 후 받은 구매 정보를 스토어에 확인하고 구독을 활성화한다
    //스토어 호출이 DB 커넥션과 유저 행 락을 잡고 있지 않도록 이 메서드에는 트랜잭션을 걸지 않는다
    public SubscriptionStatusResponse verifyAndActivate(Long userId, VerifyPurchaseRequest request) {
        //구독 상품으로 등록하지 않은 상품(일회성 상품 등)으로 구독을 받는 것 방지. 목록이 비어 있으면 상품 ID는 제한하지 않는다
        if (!subscriptionProductIds.isEmpty() && !subscriptionProductIds.contains(request.productId())) {
            throw new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED);
        }

        VerifiedPurchase verified = purchaseVerifier.verify(request.store(), request.productId(), request.purchaseToken());

        SubscriptionStatusResponse status = subscriptionService.activateFromPurchase(userId, request.store(), verified);

        //구독 지급이 끝난 뒤에만 구매 확인을 보낸다 (지급에 실패한 구매를 확인 처리하지 않도록)
        if (verified.acknowledgementPending()) {
            purchaseVerifier.acknowledge(request.store(), request.productId(), request.purchaseToken());
        }
        return status;
    }
}

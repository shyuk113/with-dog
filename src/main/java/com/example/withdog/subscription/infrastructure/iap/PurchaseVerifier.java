package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.subscription.domain.Store;

//클라이언트가 보낸 구매 정보를 스토어 서버에 직접 조회해 검증한다 (클라이언트가 보낸 값은 그대로 믿지 않는다)
public interface PurchaseVerifier {

    //purchaseToken: 구글은 purchaseToken, 애플은 transactionId
    //구매 정보가 유효하지 않으면 PURCHASE_VERIFICATION_FAILED, 결제가 완료되지 않았으면 PURCHASE_NOT_ACTIVE,
    //스토어와 통신할 수 없으면 STORE_SERVER_ERROR 예외를 던진다
    VerifiedPurchase verify(Store store, String productId, String purchaseToken);

    //구독을 실제로 지급한 뒤 스토어에 구매 확인을 보낸다 (구글은 3일 안에 확인하지 않으면 자동 환불된다)
    void acknowledge(Store store, String productId, String purchaseToken);
}

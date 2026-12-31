package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.subscription.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Optional;

//스토어 종류에 따라 구글 플레이/앱스토어 클라이언트로 검증을 위임한다
@Component
@RequiredArgsConstructor
@Profile("!local")
public class StorePurchaseVerifier implements PurchaseVerifier {

    private final GooglePlayPurchaseClient googlePlayPurchaseClient;
    private final AppStorePurchaseClient appStorePurchaseClient;

    @Override
    public VerifiedPurchase verify(Store store, String productId, String purchaseToken) {
        return switch (store) {
            case GOOGLE_PLAY -> googlePlayPurchaseClient.verify(productId, purchaseToken);
            case APP_STORE -> appStorePurchaseClient.verify(productId, purchaseToken);
        };
    }

    @Override
    public void acknowledge(Store store, String productId, String purchaseToken) {
        //애플은 서버에서 구매 확인을 보낼 필요가 없다 (앱에서 transaction.finish() 호출)
        if (store == Store.GOOGLE_PLAY) {
            googlePlayPurchaseClient.acknowledge(productId, purchaseToken);
        }
    }

    @Override
    public Optional<StorePurchaseStatus> fetchStatus(Store store, String transactionId) {
        return switch (store) {
            case GOOGLE_PLAY -> googlePlayPurchaseClient.fetchStatus(transactionId);
            case APP_STORE -> appStorePurchaseClient.fetchStatus(transactionId);
        };
    }
}

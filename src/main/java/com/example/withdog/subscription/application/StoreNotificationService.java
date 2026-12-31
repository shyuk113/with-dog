package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.domain.Store;
import com.example.withdog.subscription.infrastructure.iap.JwsPayloads;
import com.example.withdog.subscription.infrastructure.iap.PurchaseVerifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

//스토어가 보내는 구독 변경 알림(자동 갱신, 해지, 환불, 결제 실패 등) 처리
//알림 내용은 그대로 믿지 않는다. 알림에서는 "어떤 구매가 바뀌었는지"만 읽고, 실제 상태는 스토어에 다시 조회해서 반영한다
//그래서 누군가 알림을 위조해도 우리가 이미 아는 구매를 한 번 더 조회하게 만드는 것 이상은 할 수 없다
@Slf4j
@Service
public class StoreNotificationService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final PurchaseVerifier purchaseVerifier;
    private final SubscriptionService subscriptionService;
    private final ObjectMapper objectMapper;
    private final String webhookSecret;

    public StoreNotificationService(PurchaseVerifier purchaseVerifier,
                                    SubscriptionService subscriptionService,
                                    ObjectMapper objectMapper,
                                    @Value("${iap.webhook-secret:}") String webhookSecret) {
        this.purchaseVerifier = purchaseVerifier;
        this.subscriptionService = subscriptionService;
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
    }

    //구글 플레이 실시간 개발자 알림(RTDN). Cloud Pub/Sub의 push 구독이 보내는 요청 본문을 그대로 받는다
    public void handleGoogle(String token, String body) {
        requireValidToken(token);
        extractGooglePurchaseToken(body).ifPresent(purchaseToken -> sync(Store.GOOGLE_PLAY, purchaseToken));
    }

    //App Store Server Notifications V2 요청 본문을 그대로 받는다
    public void handleApple(String token, String body) {
        requireValidToken(token);
        extractAppleOriginalTransactionId(body).ifPresent(transactionId -> sync(Store.APP_STORE, transactionId));
    }

    private void sync(Store store, String transactionId) {
        //앱에서 한 번도 검증하지 않은 구매는 어느 유저의 것인지 알 수 없으므로 건너뛴다 (앱이 검증 API를 호출하면 그때 반영된다)
        if (!subscriptionService.hasPurchase(store, transactionId)) {
            return;
        }
        //스토어 조회가 실패하면 예외(503)가 그대로 나가고, 스토어가 알림을 다시 보내 준다
        purchaseVerifier.fetchStatus(store, transactionId)
                .ifPresent(status -> subscriptionService.syncPurchase(store, transactionId, status));
    }

    //Pub/Sub push 본문: {"message": {"data": "<base64 JSON>"}}
    //data: {"packageName": "...", "subscriptionNotification": {"purchaseToken": "...", "notificationType": 2}}
    //해석할 수 없는 본문은 다시 받아도 결과가 같으므로 오류로 응답하지 않고 무시한다 (오류로 응답하면 스토어가 계속 재전송한다)
    Optional<String> extractGooglePurchaseToken(String body) {
        try {
            Map<String, Object> push = objectMapper.readValue(body, MAP_TYPE);
            if (!(push.get("message") instanceof Map<?, ?> message) || !(message.get("data") instanceof String data)) {
                return Optional.empty();
            }
            String json = new String(Base64.getDecoder().decode(data), StandardCharsets.UTF_8);
            Map<String, Object> notification = objectMapper.readValue(json, MAP_TYPE);
            //테스트 알림, 일회성 상품 알림 등 구독 알림이 아닌 것은 처리하지 않는다
            if (notification.get("subscriptionNotification") instanceof Map<?, ?> subscription
                    && subscription.get("purchaseToken") instanceof String purchaseToken) {
                return Optional.of(purchaseToken);
            }
            return Optional.empty();
        } catch (Exception e) {
            log.warn("구글 플레이 알림을 해석할 수 없어 무시합니다: {}", e.getMessage());
            return Optional.empty();
        }
    }

    //본문: {"signedPayload": "<JWS>"}, payload의 data.signedTransactionInfo(JWS) 안에 originalTransactionId가 있다
    Optional<String> extractAppleOriginalTransactionId(String body) {
        try {
            Map<String, Object> request = objectMapper.readValue(body, MAP_TYPE);
            if (!(request.get("signedPayload") instanceof String signedPayload)) {
                return Optional.empty();
            }
            Map<String, Object> payload = JwsPayloads.decode(signedPayload, objectMapper);
            //구독과 무관한 알림(테스트 알림 등)에는 거래 정보가 없다
            if (!(payload.get("data") instanceof Map<?, ?> data) || !(data.get("signedTransactionInfo") instanceof String signedTransactionInfo)) {
                return Optional.empty();
            }
            return JwsPayloads.decode(signedTransactionInfo, objectMapper).get("originalTransactionId") instanceof String originalTransactionId
                    ? Optional.of(originalTransactionId)
                    : Optional.empty();
        } catch (Exception e) {
            log.warn("앱스토어 알림을 해석할 수 없어 무시합니다: {}", e.getMessage());
            return Optional.empty();
        }
    }

    //알림 URL에 붙여 둔 비밀 토큰 확인. 설정하지 않았으면 웹훅 자체를 받지 않는다
    private void requireValidToken(String token) {
        if (!StringUtils.hasText(webhookSecret) || token == null
                || !MessageDigest.isEqual(webhookSecret.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(ErrorCode.WEBHOOK_FORBIDDEN);
        }
    }
}

package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.infrastructure.iap.dto.GoogleSubscriptionResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;

//Google Play Developer API(Android Publisher v3)로 구독 구매를 검증한다
@Slf4j
@Component
@Profile("!local")
public class GooglePlayPurchaseClient {

    //이용 권한이 있는 상태: 정상 / 결제 유예 기간 / 해지했지만 만료일까지는 이용 가능
    private static final Set<String> ENTITLED_STATES = Set.of(
            "SUBSCRIPTION_STATE_ACTIVE",
            "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
            "SUBSCRIPTION_STATE_CANCELED"
    );
    private static final String ACKNOWLEDGEMENT_PENDING = "ACKNOWLEDGEMENT_STATE_PENDING";
    //구글이 "이 구매 토큰은 없다/더 이상 유효하지 않다"고 답하는 상태 코드
    private static final Set<Integer> INVALID_PURCHASE_STATUSES = Set.of(400, 404, 410);

    private final WebClient iapWebClient;
    private final GoogleAccessTokenProvider accessTokenProvider;
    private final String baseUrl;
    private final String packageName;

    public GooglePlayPurchaseClient(WebClient iapWebClient,
                                    GoogleAccessTokenProvider accessTokenProvider,
                                    @Value("${iap.google.base-url:https://androidpublisher.googleapis.com}") String baseUrl,
                                    @Value("${iap.google.package-name:}") String packageName) {
        this.iapWebClient = iapWebClient;
        this.accessTokenProvider = accessTokenProvider;
        this.baseUrl = baseUrl;
        this.packageName = packageName;
    }

    public VerifiedPurchase verify(String productId, String purchaseToken) {
        GoogleSubscriptionResponse response = fetch(purchaseToken)
                .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED));
        return toVerifiedPurchase(response, productId, purchaseToken);
    }

    //알림을 받은 뒤 구독의 현재 상태를 다시 조회한다. 구글이 모르는 토큰이면 empty
    public Optional<StorePurchaseStatus> fetchStatus(String purchaseToken) {
        return fetch(purchaseToken).flatMap(GooglePlayPurchaseClient::toStatus);
    }

    private Optional<GoogleSubscriptionResponse> fetch(String purchaseToken) {
        //토큰 발급 실패(서비스 계정 설정 오류 등)가 "유효하지 않은 구매"로 잘못 분류되지 않도록 구매 조회와 분리한다
        String accessToken = issueAccessToken();

        try {
            return Optional.ofNullable(iapWebClient.get()
                    .uri(baseUrl + "/androidpublisher/v3/applications/{packageName}/purchases/subscriptionsv2/tokens/{token}",
                            packageName, purchaseToken)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .bodyToMono(GoogleSubscriptionResponse.class)
                    .timeout(Duration.ofSeconds(5))
                    .block());
        } catch (WebClientResponseException e) {
            if (INVALID_PURCHASE_STATUSES.contains(e.getStatusCode().value())) {
                return Optional.empty();
            }
            //401/403은 서비스 계정 권한 문제, 5xx는 구글 장애 -> 유저 잘못이 아니므로 서버 오류로 처리
            log.error("구글 플레이 구매 조회 실패: status={}", e.getStatusCode().value(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        } catch (Exception e) {
            log.error("구글 플레이 구매 조회 실패: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        }
    }

    //구매 확인. 실패해도 구독 지급은 이미 끝났으므로 예외를 던지지 않고 기록만 한다 (다음 검증 요청 때 다시 시도된다)
    public void acknowledge(String productId, String purchaseToken) {
        try {
            requirePackageName();
            iapWebClient.post()
                    .uri(baseUrl + "/androidpublisher/v3/applications/{packageName}/purchases/subscriptions/{productId}/tokens/{token}:acknowledge",
                            packageName, productId, purchaseToken)
                    .headers(headers -> headers.setBearerAuth(accessTokenProvider.getAccessToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{}")
                    .retrieve()
                    .toBodilessEntity()
                    .timeout(Duration.ofSeconds(5))
                    .block();
        } catch (Exception e) {
            log.error("구글 플레이 구매 확인(acknowledge) 실패: productId={}, {}", productId, e.getMessage(), e);
        }
    }

    static VerifiedPurchase toVerifiedPurchase(GoogleSubscriptionResponse response, String productId, String purchaseToken) {
        if (response == null || response.lineItems() == null) {
            throw new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED);
        }
        //요청한 상품이 실제로 이 구매에 들어 있는지 확인 (다른 상품의 토큰으로 구독을 받는 것 방지)
        GoogleSubscriptionResponse.LineItem lineItem = response.lineItems().stream()
                .filter(item -> productId.equals(item.productId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED));

        if (!ENTITLED_STATES.contains(response.subscriptionState()) || lineItem.expiryTime() == null) {
            throw new BusinessException(ErrorCode.PURCHASE_NOT_ACTIVE);
        }

        return new VerifiedPurchase(
                purchaseToken,
                productId,
                Instant.parse(lineItem.expiryTime()),
                ACKNOWLEDGEMENT_PENDING.equals(response.acknowledgementState())
        );
    }

    //구독에 상품이 여러 개 묶여 있으면 만료가 가장 늦은 상품을 기준으로 본다
    static Optional<StorePurchaseStatus> toStatus(GoogleSubscriptionResponse response) {
        if (response.lineItems() == null) {
            return Optional.empty();
        }
        return response.lineItems().stream()
                .filter(item -> item.productId() != null && item.expiryTime() != null)
                .max(Comparator.comparing(item -> Instant.parse(item.expiryTime())))
                .map(item -> new StorePurchaseStatus(
                        item.productId(),
                        Instant.parse(item.expiryTime()),
                        ENTITLED_STATES.contains(response.subscriptionState())));
    }

    private String issueAccessToken() {
        try {
            requirePackageName();
            return accessTokenProvider.getAccessToken();
        } catch (Exception e) {
            log.error("구글 액세스 토큰 발급 실패: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        }
    }

    private void requirePackageName() {
        if (!StringUtils.hasText(packageName)) {
            throw new IllegalStateException("구글 플레이 설정(iap.google.package-name)이 없습니다.");
        }
    }
}

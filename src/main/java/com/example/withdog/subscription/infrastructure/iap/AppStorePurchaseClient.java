package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import tools.jackson.databind.ObjectMapper;

import java.security.PrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

//App Store Server API로 구독 구매를 검증한다
@Slf4j
@Component
@Profile("!local")
public class AppStorePurchaseClient {

    private static final String AUDIENCE = "appstoreconnect-v1";
    //애플이 "이 거래는 없다/잘못된 거래 ID다"라고 답하는 상태 코드
    private static final Set<Integer> INVALID_PURCHASE_STATUSES = Set.of(400, 404);
    //구독 상태 코드 중 이용 권한이 있는 것: 1(활성), 4(결제 유예 기간). 2(만료), 3(결제 재시도 중), 5(환불/취소)는 권한 없음
    private static final Set<Integer> ENTITLED_STATUSES = Set.of(1, 4);

    private final WebClient iapWebClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String sandboxBaseUrl;
    private final boolean allowSandbox;
    private final String bundleId;
    private final String issuerId;
    private final String keyId;
    private final String privateKeyPem;

    private PrivateKey privateKey;

    public AppStorePurchaseClient(WebClient iapWebClient,
                                  ObjectMapper objectMapper,
                                  @Value("${iap.apple.base-url:https://api.storekit.itunes.apple.com}") String baseUrl,
                                  @Value("${iap.apple.sandbox-base-url:https://api.storekit-sandbox.itunes.apple.com}") String sandboxBaseUrl,
                                  @Value("${iap.apple.allow-sandbox:false}") boolean allowSandbox,
                                  @Value("${iap.apple.bundle-id:}") String bundleId,
                                  @Value("${iap.apple.issuer-id:}") String issuerId,
                                  @Value("${iap.apple.key-id:}") String keyId,
                                  @Value("${iap.apple.private-key:}") String privateKeyPem) {
        this.iapWebClient = iapWebClient;
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.sandboxBaseUrl = sandboxBaseUrl;
        this.allowSandbox = allowSandbox;
        this.bundleId = bundleId;
        this.issuerId = issuerId;
        this.keyId = keyId;
        this.privateKeyPem = privateKeyPem;
    }

    public VerifiedPurchase verify(String productId, String transactionId) {
        Map<String, Object> response = get("/inApps/v1/transactions/{transactionId}", transactionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED));
        if (!(response.get("signedTransactionInfo") instanceof String signedTransactionInfo)) {
            log.error("앱스토어 거래 조회 응답에 signedTransactionInfo가 없습니다.");
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        }
        return toVerifiedPurchase(decodePayload(signedTransactionInfo), bundleId, productId);
    }

    //알림을 받은 뒤 구독의 현재 상태를 다시 조회한다 (Get All Subscription Statuses). 애플이 모르는 거래면 empty
    public Optional<StorePurchaseStatus> fetchStatus(String originalTransactionId) {
        return get("/inApps/v1/subscriptions/{transactionId}", originalTransactionId)
                .flatMap(response -> toStatus(response, originalTransactionId));
    }

    //운영 환경에서 먼저 찾고, 없으면(샌드박스 허용 시) 샌드박스에서 다시 찾는다. 애플이 모르는 거래면 empty
    //앱 심사는 운영 서버를 상대로 샌드박스 결제를 하므로, 심사 기간에는 allow-sandbox를 켜야 한다
    private Optional<Map<String, Object>> get(String pathTemplate, String transactionId) {
        try {
            String token = createToken(Instant.now());
            try {
                return Optional.ofNullable(request(baseUrl + pathTemplate, transactionId, token));
            } catch (WebClientResponseException e) {
                if (e.getStatusCode().value() == 404 && allowSandbox) {
                    return Optional.ofNullable(request(sandboxBaseUrl + pathTemplate, transactionId, token));
                }
                throw e;
            }
        } catch (WebClientResponseException e) {
            if (INVALID_PURCHASE_STATUSES.contains(e.getStatusCode().value())) {
                return Optional.empty();
            }
            //401은 API 키 설정 문제, 5xx는 애플 장애 -> 유저 잘못이 아니므로 서버 오류로 처리
            log.error("앱스토어 구매 조회 실패: status={}", e.getStatusCode().value(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        } catch (Exception e) {
            log.error("앱스토어 구매 조회 실패: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        }
    }

    private Map<String, Object> request(String uriTemplate, String transactionId, String token) {
        return iapWebClient.get()
                .uri(uriTemplate, transactionId)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .timeout(Duration.ofSeconds(5))
                .block();
    }

    //App Store Server API 호출용 JWT (ES256, App Store Connect에서 발급한 인앱결제 키로 서명)
    private synchronized String createToken(Instant now) {
        if (!StringUtils.hasText(bundleId) || !StringUtils.hasText(issuerId) || !StringUtils.hasText(keyId) || !StringUtils.hasText(privateKeyPem)) {
            throw new IllegalStateException("앱스토어 설정(iap.apple.bundle-id, issuer-id, key-id, private-key)이 없습니다.");
        }
        if (privateKey == null) {
            privateKey = PemKeys.parsePkcs8(privateKeyPem, "EC");
        }
        return createToken(issuerId, keyId, bundleId, privateKey, now);
    }

    static String createToken(String issuerId, String keyId, String bundleId, PrivateKey privateKey, Instant now) {
        return Jwts.builder()
                .header().keyId(keyId).type("JWT").and()
                .issuer(issuerId)
                .audience().single(AUDIENCE)
                .claim("bid", bundleId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(5))))
                .signWith(privateKey, Jwts.SIG.ES256)
                .compact();
    }

    //signedTransactionInfo(JWS)의 payload를 읽는다
    //TLS로 애플 서버에서 직접 받은 응답이므로 JWS 서명(x5c 인증서 체인)은 따로 검증하지 않는다
    Map<String, Object> decodePayload(String signedTransactionInfo) {
        try {
            return JwsPayloads.decode(signedTransactionInfo, objectMapper);
        } catch (Exception e) {
            log.error("앱스토어 거래 정보 해석 실패: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.STORE_SERVER_ERROR);
        }
    }

    //구독 상태 조회 응답에서 해당 구매(originalTransactionId)의 최신 거래를 찾아 상태를 읽는다
    //응답 구조: data[].lastTransactions[] = { originalTransactionId, status, signedTransactionInfo }
    Optional<StorePurchaseStatus> toStatus(Map<String, Object> response, String originalTransactionId) {
        if (!(response.get("data") instanceof List<?> groups)) {
            return Optional.empty();
        }
        for (Object group : groups) {
            if (!(group instanceof Map<?, ?> groupMap) || !(groupMap.get("lastTransactions") instanceof List<?> lastTransactions)) {
                continue;
            }
            for (Object item : lastTransactions) {
                if (item instanceof Map<?, ?> last
                        && originalTransactionId.equals(last.get("originalTransactionId"))
                        && last.get("signedTransactionInfo") instanceof String signedTransactionInfo) {
                    return toStatus(last.get("status"), decodePayload(signedTransactionInfo));
                }
            }
        }
        return Optional.empty();
    }

    private Optional<StorePurchaseStatus> toStatus(Object status, Map<String, Object> transaction) {
        if (!bundleId.equals(transaction.get("bundleId"))
                || !(transaction.get("productId") instanceof String productId)
                || !(transaction.get("expiresDate") instanceof Number expiresDate)) {
            return Optional.empty();
        }
        boolean entitled = status instanceof Number statusCode
                && ENTITLED_STATUSES.contains(statusCode.intValue())
                && transaction.get("revocationDate") == null;
        return Optional.of(new StorePurchaseStatus(productId, Instant.ofEpochMilli(expiresDate.longValue()), entitled));
    }

    static VerifiedPurchase toVerifiedPurchase(Map<String, Object> transaction, String bundleId, String productId) {
        //다른 앱의 거래이거나 요청한 상품과 다른 거래로 구독을 받는 것 방지
        if (!bundleId.equals(transaction.get("bundleId")) || !productId.equals(transaction.get("productId"))) {
            throw new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED);
        }
        //환불/취소된 거래이거나, 만료일이 없는 거래(구독이 아닌 상품)
        if (transaction.get("revocationDate") != null || !(transaction.get("expiresDate") instanceof Number expiresDate)) {
            throw new BusinessException(ErrorCode.PURCHASE_NOT_ACTIVE);
        }
        if (!(transaction.get("originalTransactionId") instanceof String originalTransactionId)) {
            throw new BusinessException(ErrorCode.PURCHASE_VERIFICATION_FAILED);
        }
        //갱신될 때마다 transactionId는 바뀌지만 originalTransactionId는 유지되므로 이것으로 구매를 식별한다
        return new VerifiedPurchase(originalTransactionId, productId, Instant.ofEpochMilli(expiresDate.longValue()), false);
    }
}

package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppStorePurchaseClientTest {

    private static final String BUNDLE_ID = "com.example.withdog";
    private static final String PRODUCT_ID = "premium_monthly";
    private static final long EXPIRES_MS = 1801278000000L;

    private Map<String, Object> transaction() {
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("bundleId", BUNDLE_ID);
        transaction.put("productId", PRODUCT_ID);
        transaction.put("transactionId", "2000000900000002");
        transaction.put("originalTransactionId", "2000000900000001");
        transaction.put("expiresDate", EXPIRES_MS);
        return transaction;
    }

    @Test
    void 구독_거래면_원본_거래_ID와_만료_시각을_읽는다() {
        VerifiedPurchase purchase = AppStorePurchaseClient.toVerifiedPurchase(transaction(), BUNDLE_ID, PRODUCT_ID);

        //갱신되어도 바뀌지 않는 originalTransactionId로 구매를 식별한다
        assertThat(purchase.transactionId()).isEqualTo("2000000900000001");
        assertThat(purchase.expiresAt()).isEqualTo(Instant.ofEpochMilli(EXPIRES_MS));
        assertThat(purchase.acknowledgementPending()).isFalse();
    }

    @Test
    void 다른_앱이나_다른_상품의_거래는_거절한다() {
        Map<String, Object> otherApp = transaction();
        otherApp.put("bundleId", "com.other.app");
        Map<String, Object> otherProduct = transaction();
        otherProduct.put("productId", "other_product");

        assertThatThrownBy(() -> AppStorePurchaseClient.toVerifiedPurchase(otherApp, BUNDLE_ID, PRODUCT_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_VERIFICATION_FAILED);
        assertThatThrownBy(() -> AppStorePurchaseClient.toVerifiedPurchase(otherProduct, BUNDLE_ID, PRODUCT_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_VERIFICATION_FAILED);
    }

    @Test
    void 환불된_거래와_만료일이_없는_거래는_거절한다() {
        Map<String, Object> revoked = transaction();
        revoked.put("revocationDate", 1790000000000L);
        Map<String, Object> notSubscription = transaction();
        notSubscription.remove("expiresDate");

        assertThatThrownBy(() -> AppStorePurchaseClient.toVerifiedPurchase(revoked, BUNDLE_ID, PRODUCT_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_NOT_ACTIVE);
        assertThatThrownBy(() -> AppStorePurchaseClient.toVerifiedPurchase(notSubscription, BUNDLE_ID, PRODUCT_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_NOT_ACTIVE);
    }

    @Test
    void 서명된_거래_정보의_payload를_해석한다() {
        AppStorePurchaseClient client = new AppStorePurchaseClient(WebClient.create(), JsonMapper.builder().build(),
                "https://prod.invalid", "https://sandbox.invalid", false, BUNDLE_ID, "issuer", "key", "");
        String payload = "{\"bundleId\":\"" + BUNDLE_ID + "\",\"productId\":\"" + PRODUCT_ID + "\","
                + "\"originalTransactionId\":\"2000000900000001\",\"expiresDate\":" + EXPIRES_MS + "}";
        String jws = "eyJhbGciOiJFUzI1NiJ9."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + ".signature";

        VerifiedPurchase purchase = AppStorePurchaseClient.toVerifiedPurchase(client.decodePayload(jws), BUNDLE_ID, PRODUCT_ID);

        assertThat(purchase.transactionId()).isEqualTo("2000000900000001");
        assertThat(purchase.expiresAt()).isEqualTo(Instant.ofEpochMilli(EXPIRES_MS));
    }

    private AppStorePurchaseClient client() {
        return new AppStorePurchaseClient(WebClient.create(), JsonMapper.builder().build(),
                "https://prod.invalid", "https://sandbox.invalid", false, BUNDLE_ID, "issuer", "key", "");
    }

    private static String jws(String payloadJson) {
        return "eyJhbGciOiJFUzI1NiJ9."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8))
                + ".signature";
    }

    //Get All Subscription Statuses 응답
    private static Map<String, Object> statusResponse(int status, String transactionJson) {
        return Map.of("data", List.of(Map.of("lastTransactions", List.of(
                Map.of("originalTransactionId", "other", "status", 1, "signedTransactionInfo", jws("{}")),
                Map.of("originalTransactionId", "2000000900000001", "status", status, "signedTransactionInfo", jws(transactionJson))))));
    }

    private static String transactionJson(String extra) {
        return "{\"bundleId\":\"" + BUNDLE_ID + "\",\"productId\":\"" + PRODUCT_ID + "\","
                + "\"originalTransactionId\":\"2000000900000001\",\"expiresDate\":" + EXPIRES_MS + extra + "}";
    }

    @Test
    void 구독_상태_조회_응답에서_해당_구매의_최신_상태를_읽는다() {
        StorePurchaseStatus status = client().toStatus(statusResponse(1, transactionJson("")), "2000000900000001").orElseThrow();

        assertThat(status.entitled()).isTrue();
        assertThat(status.productId()).isEqualTo(PRODUCT_ID);
        assertThat(status.expiresAt()).isEqualTo(Instant.ofEpochMilli(EXPIRES_MS));
    }

    @Test
    void 만료_결제재시도_환불_상태는_이용_권한이_없다() {
        for (int status : List.of(2, 3, 5)) {
            assertThat(client().toStatus(statusResponse(status, transactionJson("")), "2000000900000001").orElseThrow().entitled()).isFalse();
        }
        //상태 코드는 활성이어도 환불 시각이 있으면 권한 없음
        assertThat(client().toStatus(statusResponse(1, transactionJson(",\"revocationDate\":1790000000000")), "2000000900000001")
                .orElseThrow().entitled()).isFalse();
        //유예 기간은 권한 있음
        assertThat(client().toStatus(statusResponse(4, transactionJson("")), "2000000900000001").orElseThrow().entitled()).isTrue();
    }

    @Test
    void 구독_상태_조회_응답에_해당_구매가_없으면_empty() {
        assertThat(client().toStatus(statusResponse(1, transactionJson("")), "unknown")).isEmpty();
        assertThat(client().toStatus(Map.of(), "2000000900000001")).isEmpty();
    }

    @Test
    void 인앱결제_키로_서명한_API_호출용_JWT를_만든다() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair keyPair = generator.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";

        String token = AppStorePurchaseClient.createToken("issuer-id", "KEY123", BUNDLE_ID, PemKeys.parsePkcs8(pem, "EC"), Instant.now());

        Jws<Claims> jws = Jwts.parser().verifyWith(keyPair.getPublic()).build().parseSignedClaims(token);
        assertThat(jws.getHeader().getAlgorithm()).isEqualTo("ES256");
        assertThat(jws.getHeader().getKeyId()).isEqualTo("KEY123");
        assertThat(jws.getPayload().getIssuer()).isEqualTo("issuer-id");
        assertThat(jws.getPayload().getAudience()).containsExactly("appstoreconnect-v1");
        assertThat(jws.getPayload().get("bid", String.class)).isEqualTo(BUNDLE_ID);
    }
}

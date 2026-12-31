package com.example.withdog.subscription.infrastructure.iap;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.infrastructure.iap.dto.GoogleSubscriptionResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GooglePlayPurchaseClientTest {

    private static final String PRODUCT_ID = "premium_monthly";
    private static final String EXPIRY = "2027-01-30T03:00:00.123Z";

    private GoogleSubscriptionResponse response(String state, String acknowledgementState, String productId, String expiryTime) {
        return new GoogleSubscriptionResponse(state, acknowledgementState,
                List.of(new GoogleSubscriptionResponse.LineItem(productId, expiryTime)));
    }

    @Test
    void 활성_구독이면_만료_시각과_구매_확인_필요_여부를_읽는다() {
        VerifiedPurchase purchase = GooglePlayPurchaseClient.toVerifiedPurchase(
                response("SUBSCRIPTION_STATE_ACTIVE", "ACKNOWLEDGEMENT_STATE_PENDING", PRODUCT_ID, EXPIRY), PRODUCT_ID, "token");

        assertThat(purchase.transactionId()).isEqualTo("token");
        assertThat(purchase.productId()).isEqualTo(PRODUCT_ID);
        assertThat(purchase.expiresAt()).isEqualTo(Instant.parse(EXPIRY));
        assertThat(purchase.acknowledgementPending()).isTrue();
    }

    @Test
    void 해지했지만_만료_전인_구독과_유예_기간_구독은_이용_권한이_있다() {
        assertThat(GooglePlayPurchaseClient.toVerifiedPurchase(
                response("SUBSCRIPTION_STATE_CANCELED", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY), PRODUCT_ID, "token")
                .acknowledgementPending()).isFalse();
        assertThat(GooglePlayPurchaseClient.toVerifiedPurchase(
                response("SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY), PRODUCT_ID, "token")
                .expiresAt()).isEqualTo(Instant.parse(EXPIRY));
    }

    @Test
    void 만료_결제대기_보류_상태의_구독은_거절한다() {
        for (String state : List.of("SUBSCRIPTION_STATE_EXPIRED", "SUBSCRIPTION_STATE_PENDING", "SUBSCRIPTION_STATE_ON_HOLD", "SUBSCRIPTION_STATE_PAUSED")) {
            assertThatThrownBy(() -> GooglePlayPurchaseClient.toVerifiedPurchase(
                    response(state, "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY), PRODUCT_ID, "token"))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_NOT_ACTIVE);
        }
    }

    @Test
    void 요청한_상품이_구매에_없으면_거절한다() {
        assertThatThrownBy(() -> GooglePlayPurchaseClient.toVerifiedPurchase(
                response("SUBSCRIPTION_STATE_ACTIVE", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", "other_product", EXPIRY), PRODUCT_ID, "token"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_VERIFICATION_FAILED);
    }

    @Test
    void 응답이_비어_있으면_거절한다() {
        assertThatThrownBy(() -> GooglePlayPurchaseClient.toVerifiedPurchase(null, PRODUCT_ID, "token"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_VERIFICATION_FAILED);
    }

    @Test
    void 현재_상태_조회에서는_이용_권한이_없는_구독도_거절하지_않고_상태로_돌려준다() {
        StorePurchaseStatus active = GooglePlayPurchaseClient.toStatus(
                response("SUBSCRIPTION_STATE_ACTIVE", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY)).orElseThrow();
        StorePurchaseStatus expired = GooglePlayPurchaseClient.toStatus(
                response("SUBSCRIPTION_STATE_EXPIRED", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY)).orElseThrow();
        StorePurchaseStatus onHold = GooglePlayPurchaseClient.toStatus(
                response("SUBSCRIPTION_STATE_ON_HOLD", "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED", PRODUCT_ID, EXPIRY)).orElseThrow();

        assertThat(active.entitled()).isTrue();
        assertThat(active.productId()).isEqualTo(PRODUCT_ID);
        assertThat(active.expiresAt()).isEqualTo(Instant.parse(EXPIRY));
        assertThat(expired.entitled()).isFalse();
        assertThat(onHold.entitled()).isFalse();
    }

    @Test
    void 현재_상태_조회에서_상품_정보가_없으면_empty() {
        assertThat(GooglePlayPurchaseClient.toStatus(new GoogleSubscriptionResponse("SUBSCRIPTION_STATE_ACTIVE", null, null))).isEmpty();
        assertThat(GooglePlayPurchaseClient.toStatus(new GoogleSubscriptionResponse("SUBSCRIPTION_STATE_ACTIVE", null, List.of()))).isEmpty();
    }

    @Test
    void 서비스_계정_개인키로_서명한_토큰_교환용_JWT를_만든다() throws Exception {
        KeyPair keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        //환경변수에 한 줄로 넣은 형태(줄바꿈이 \n 문자열)로 PEM을 만든다
        String pem = "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----\\n";
        String tokenUri = "https://oauth2.googleapis.com/token";

        String assertion = GoogleAccessTokenProvider.createAssertion(
                "svc@project.iam.gserviceaccount.com", PemKeys.parsePkcs8(pem, "RSA"), tokenUri, Instant.now());

        Claims claims = Jwts.parser().verifyWith(keyPair.getPublic()).build().parseSignedClaims(assertion).getPayload();
        assertThat(claims.getIssuer()).isEqualTo("svc@project.iam.gserviceaccount.com");
        assertThat(claims.getAudience()).containsExactly(tokenUri);
        assertThat(claims.get("scope", String.class)).isEqualTo(GoogleAccessTokenProvider.SCOPE);
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }
}

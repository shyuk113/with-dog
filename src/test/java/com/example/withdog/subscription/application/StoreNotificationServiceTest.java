package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.application.dto.VerifyPurchaseRequest;
import com.example.withdog.subscription.domain.Store;
import com.example.withdog.subscription.infrastructure.iap.MockPurchaseVerifier;
import com.example.withdog.subscription.infrastructure.iap.StorePurchaseStatus;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//스토어 쪽 상태는 MockPurchaseVerifier.overrideStatus로 바꿔 가며 갱신/환불 알림을 흉내 낸다
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class StoreNotificationServiceTest {

    private static final String SECRET = "test-webhook-secret";
    private static final String PRODUCT_ID = "premium_monthly";
    private static final String TOKEN = "valid-token-1";

    @Autowired
    private StoreNotificationService storeNotificationService;

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private SubscriptionService subscriptionService;

    @Autowired
    private MockPurchaseVerifier mockPurchaseVerifier;

    @Autowired
    private UserRepository userRepository;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(User.createUserLocal("보호자", "guardian@example.com", "encoded-password", "서울")).getId();
    }

    @AfterEach
    void tearDown() {
        mockPurchaseVerifier.clearOverrides();
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    //Cloud Pub/Sub push 구독이 보내는 본문
    private static String googlePush(String purchaseToken) {
        String notification = "{\"version\":\"1.0\",\"packageName\":\"com.example.withdog\",\"eventTimeMillis\":\"1800000000000\","
                + "\"subscriptionNotification\":{\"version\":\"1.0\",\"notificationType\":2,\"purchaseToken\":\"" + purchaseToken + "\",\"subscriptionId\":\"" + PRODUCT_ID + "\"}}";
        return "{\"message\":{\"data\":\"" + base64(notification) + "\",\"messageId\":\"1\"},\"subscription\":\"projects/p/subscriptions/s\"}";
    }

    //App Store Server Notifications V2 본문 (서명 부분은 검증하지 않으므로 임의 값)
    private static String applePush(String originalTransactionId) {
        String transaction = "eyJhbGciOiJFUzI1NiJ9." + base64Url("{\"originalTransactionId\":\"" + originalTransactionId + "\"}") + ".sig";
        String payload = "{\"notificationType\":\"DID_RENEW\",\"data\":{\"signedTransactionInfo\":\"" + transaction + "\"}}";
        return "{\"signedPayload\":\"eyJhbGciOiJFUzI1NiJ9." + base64Url(payload) + ".sig\"}";
    }

    private void purchase(Store store) {
        purchaseService.verifyAndActivate(userId, new VerifyPurchaseRequest(store, PRODUCT_ID, TOKEN));
    }

    @Test
    void 구글_자동_갱신_알림을_받으면_구독_만료일이_연장된다() {
        purchase(Store.GOOGLE_PLAY);
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(60)), true));

        storeNotificationService.handleGoogle(SECRET, googlePush(TOKEN));

        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);
        assertThat(status.premium()).isTrue();
        assertThat(status.premiumExpiresAt()).isAfter(LocalDateTime.now().plusDays(59));
    }

    @Test
    void 구글_환불_알림을_받으면_구독이_즉시_종료된다() {
        purchase(Store.GOOGLE_PLAY);
        //스토어는 이용 권한이 없다고 하지만 만료 시각은 아직 미래인 상태
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(20)), false));

        storeNotificationService.handleGoogle(SECRET, googlePush(TOKEN));

        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);
        assertThat(status.premium()).isFalse();
        assertThat(status.remainingFreeScans()).isNotNull();
    }

    @Test
    void 애플_갱신_알림을_받으면_구독_만료일이_연장된다() {
        purchase(Store.APP_STORE);
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(60)), true));

        storeNotificationService.handleApple(SECRET, applePush(TOKEN));

        assertThat(subscriptionService.getStatus(userId).premiumExpiresAt()).isAfter(LocalDateTime.now().plusDays(59));
    }

    @Test
    void 애플_환불_알림을_받으면_구독이_즉시_종료된다() {
        purchase(Store.APP_STORE);
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(20)), false));

        storeNotificationService.handleApple(SECRET, applePush(TOKEN));

        assertThat(subscriptionService.getStatus(userId).premium()).isFalse();
    }

    @Test
    void 구매가_환불되어도_관리자가_부여한_기간은_유지된다() {
        SubscriptionStatusResponse granted = subscriptionService.grant(userId, 10);
        purchase(Store.GOOGLE_PLAY);
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(20)), false));

        storeNotificationService.handleGoogle(SECRET, googlePush(TOKEN));

        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);
        assertThat(status.premium()).isTrue();
        assertThat(status.premiumExpiresAt()).isEqualTo(granted.premiumExpiresAt());
    }

    @Test
    void 우리가_모르는_구매의_알림은_무시한다() {
        assertThatCode(() -> storeNotificationService.handleGoogle(SECRET, googlePush("unknown-token"))).doesNotThrowAnyException();
        assertThat(subscriptionService.getStatus(userId).premium()).isFalse();
    }

    @Test
    void 해석할_수_없는_알림과_구독과_무관한_알림은_오류_없이_무시한다() {
        purchase(Store.GOOGLE_PLAY);
        String testNotification = "{\"message\":{\"data\":\"" + base64("{\"testNotification\":{\"version\":\"1.0\"}}") + "\"}}";

        assertThatCode(() -> {
            storeNotificationService.handleGoogle(SECRET, "not json");
            storeNotificationService.handleGoogle(SECRET, testNotification);
            storeNotificationService.handleApple(SECRET, "{\"signedPayload\":\"broken\"}");
            storeNotificationService.handleApple(SECRET, "{}");
        }).doesNotThrowAnyException();
        assertThat(subscriptionService.getStatus(userId).premium()).isTrue();
    }

    @Test
    void 비밀_토큰이_없거나_틀리면_거절한다() {
        purchase(Store.GOOGLE_PLAY);
        mockPurchaseVerifier.overrideStatus(TOKEN, new StorePurchaseStatus(PRODUCT_ID, Instant.now().plus(Duration.ofDays(20)), false));

        assertThatThrownBy(() -> storeNotificationService.handleGoogle("wrong", googlePush(TOKEN)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.WEBHOOK_FORBIDDEN);
        assertThatThrownBy(() -> storeNotificationService.handleApple(null, applePush(TOKEN)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.WEBHOOK_FORBIDDEN);
        assertThat(subscriptionService.getStatus(userId).premium()).isTrue();
    }
}

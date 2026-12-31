package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.application.dto.VerifyPurchaseRequest;
import com.example.withdog.subscription.domain.Store;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//local 프로필의 MockPurchaseVerifier 사용 (invalid...: 없는 구매, expired...: 만료된 구독, 그 외: 30일 남은 구독)
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class PurchaseServiceTest {

    private static final String PRODUCT_ID = "premium_monthly";

    @Autowired
    private PurchaseService purchaseService;

    @Autowired
    private SubscriptionService subscriptionService;

    @Autowired
    private UserRepository userRepository;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(User.createUserLocal("보호자", "guardian@example.com", "encoded-password", "서울")).getId();
    }

    private VerifyPurchaseRequest request(Store store, String purchaseToken) {
        return new VerifyPurchaseRequest(store, PRODUCT_ID, purchaseToken);
    }

    @Test
    void 유효한_구매를_검증하면_스토어_만료일까지_구독이_활성화된다() {
        SubscriptionStatusResponse status = purchaseService.verifyAndActivate(userId, request(Store.GOOGLE_PLAY, "valid-token-1"));

        assertThat(status.premium()).isTrue();
        assertThat(status.remainingFreeScans()).isNull();
        assertThat(status.premiumExpiresAt()).isAfter(LocalDateTime.now().plusDays(29));
        assertThat(status.premiumExpiresAt()).isBefore(LocalDateTime.now().plusDays(31));
    }

    @Test
    void 같은_구매를_다시_검증해도_구독_기간이_중복으로_늘어나지_않는다() {
        purchaseService.verifyAndActivate(userId, request(Store.APP_STORE, "valid-token-1"));
        SubscriptionStatusResponse second = purchaseService.verifyAndActivate(userId, request(Store.APP_STORE, "valid-token-1"));

        assertThat(second.premium()).isTrue();
        assertThat(second.premiumExpiresAt()).isBefore(LocalDateTime.now().plusDays(31));
    }

    @Test
    void 다른_계정에서_이미_사용한_구매로는_구독을_받을_수_없다() {
        purchaseService.verifyAndActivate(userId, request(Store.GOOGLE_PLAY, "valid-token-1"));
        Long otherUserId = userRepository.save(User.createUserLocal("타인", "other@example.com", "encoded-password", "부산")).getId();

        assertThatThrownBy(() -> purchaseService.verifyAndActivate(otherUserId, request(Store.GOOGLE_PLAY, "valid-token-1")))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_ALREADY_USED);
        assertThat(subscriptionService.getStatus(otherUserId).premium()).isFalse();
    }

    @Test
    void 스토어가_다르면_같은_토큰_값이어도_별개의_구매로_본다() {
        purchaseService.verifyAndActivate(userId, request(Store.GOOGLE_PLAY, "valid-token-1"));
        Long otherUserId = userRepository.save(User.createUserLocal("타인", "other@example.com", "encoded-password", "부산")).getId();

        SubscriptionStatusResponse status = purchaseService.verifyAndActivate(otherUserId, request(Store.APP_STORE, "valid-token-1"));

        assertThat(status.premium()).isTrue();
    }

    @Test
    void 만료된_구독으로는_활성화되지_않는다() {
        assertThatThrownBy(() -> purchaseService.verifyAndActivate(userId, request(Store.GOOGLE_PLAY, "expired-token")))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_NOT_ACTIVE);
        assertThat(subscriptionService.getStatus(userId).premium()).isFalse();
    }

    @Test
    void 스토어에_없는_구매_정보는_거절된다() {
        assertThatThrownBy(() -> purchaseService.verifyAndActivate(userId, request(Store.APP_STORE, "invalid-token")))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PURCHASE_VERIFICATION_FAILED);
    }

    @Test
    void 관리자가_부여한_더_긴_구독_기간은_구매_검증으로_줄어들지_않는다() {
        SubscriptionStatusResponse granted = subscriptionService.grant(userId, 90);

        SubscriptionStatusResponse status = purchaseService.verifyAndActivate(userId, request(Store.GOOGLE_PLAY, "valid-token-1"));

        assertThat(status.premiumExpiresAt()).isEqualTo(granted.premiumExpiresAt());
    }
}

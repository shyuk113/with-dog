package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.domain.AiScanUsage;
import com.example.withdog.subscription.domain.AiScanUsageRepository;
import com.example.withdog.subscription.domain.Purchase;
import com.example.withdog.subscription.domain.PurchaseRepository;
import com.example.withdog.subscription.domain.Store;
import com.example.withdog.subscription.domain.Subscription;
import com.example.withdog.subscription.domain.SubscriptionRepository;
import com.example.withdog.subscription.infrastructure.iap.VerifiedPurchase;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final AiScanUsageRepository aiScanUsageRepository;
    private final PurchaseRepository purchaseRepository;
    private final UserRepository userRepository;
    private final int freeMonthlyScanLimit;

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
                               AiScanUsageRepository aiScanUsageRepository,
                               PurchaseRepository purchaseRepository,
                               UserRepository userRepository,
                               @Value("${subscription.free-monthly-scan-limit:5}") int freeMonthlyScanLimit) {
        this.purchaseRepository = purchaseRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.aiScanUsageRepository = aiScanUsageRepository;
        this.userRepository = userRepository;
        this.freeMonthlyScanLimit = freeMonthlyScanLimit;
    }

    //AI 스캔(OCR) 1회 사용 처리. 무료 유저가 이번 달 한도를 다 썼으면 예외를 던진다
    //호출한 쪽 트랜잭션에 참여하므로, 이후 OCR 호출이 실패해 롤백되면 사용 횟수도 함께 되돌아간다
    @Transactional
    public void consumeAiScan(Long userId) {
        //유저 행을 잠가 같은 유저의 동시 스캔 요청을 직렬화한다 (동시에 요청해 한도를 넘기는 것을 방지)
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        LocalDate usageMonth = monthOf(now);

        AiScanUsage usage = aiScanUsageRepository.findByUserIdAndUsageMonth(userId, usageMonth)
                .orElseGet(() -> aiScanUsageRepository.save(AiScanUsage.start(user, usageMonth)));

        if (!isPremium(userId, now) && usage.hasReached(freeMonthlyScanLimit)) {
            throw new BusinessException(ErrorCode.AI_SCAN_LIMIT_EXCEEDED);
        }
        //구독 중에도 횟수는 기록한다 (AI 호출 비용 파악용)
        usage.increase();
    }

    //내 구독 상태와 이번 달 AI 스캔 사용량 조회
    @Transactional(readOnly = true)
    public SubscriptionStatusResponse getStatus(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        Optional<Subscription> subscription = subscriptionRepository.findByUserId(userId);
        boolean premium = subscription.map(s -> s.isActive(now)).orElse(false);

        int used = aiScanUsageRepository.findByUserIdAndUsageMonth(userId, monthOf(now))
                .map(AiScanUsage::getUsedCount)
                .orElse(0);

        return new SubscriptionStatusResponse(
                premium,
                subscription.map(Subscription::getExpiresAt).orElse(null),
                freeMonthlyScanLimit,
                used,
                premium ? null : Math.max(0, freeMonthlyScanLimit - used)
        );
    }

    //관리자가 직접 구독 기간을 부여/연장 (보상, 고객 지원 등). 결제로 인한 활성화는 activateFromPurchase가 담당한다
    @Transactional
    public SubscriptionStatusResponse grant(Long userId, int days) {
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();

        subscriptionRepository.findByUserId(userId)
                .ifPresentOrElse(
                        subscription -> subscription.extend(now, days),
                        () -> subscriptionRepository.save(Subscription.start(user, now, days))
                );
        return getStatus(userId);
    }

    //스토어에서 검증된 구매로 구독을 활성화한다. 같은 구매를 다시 보내도(자동 갱신, 구매 복원) 결과는 같다
    @Transactional
    public SubscriptionStatusResponse activateFromPurchase(Long userId, Store store, VerifiedPurchase verified) {
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        //시각은 서버 기준 시간대(KST)의 LocalDateTime으로 저장한다
        LocalDateTime expiresAt = LocalDateTime.ofInstant(verified.expiresAt(), ZoneId.systemDefault());
        if (!expiresAt.isAfter(LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.PURCHASE_NOT_ACTIVE);
        }

        String transactionKey = sha256(verified.transactionId());
        purchaseRepository.findByStoreAndTransactionKey(store, transactionKey)
                .ifPresentOrElse(
                        purchase -> {
                            //한 번의 결제로 여러 계정이 구독을 받는 것 방지
                            if (!purchase.isOwnedBy(userId)) {
                                throw new BusinessException(ErrorCode.PURCHASE_ALREADY_USED);
                            }
                            purchase.renew(verified.productId(), expiresAt);
                        },
                        () -> purchaseRepository.save(Purchase.record(user, store, transactionKey, verified.productId(), expiresAt))
                );

        subscriptionRepository.findByUserId(userId)
                .ifPresentOrElse(
                        subscription -> subscription.activateUntil(expiresAt),
                        () -> subscriptionRepository.save(Subscription.startUntil(user, expiresAt))
                );
        return getStatus(userId);
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean isPremium(Long userId, LocalDateTime now) {
        return subscriptionRepository.findByUserId(userId)
                .map(subscription -> subscription.isActive(now))
                .orElse(false);
    }

    private LocalDate monthOf(LocalDateTime now) {
        return now.toLocalDate().withDayOfMonth(1);
    }
}

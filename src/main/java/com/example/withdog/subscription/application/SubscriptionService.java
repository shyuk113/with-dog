package com.example.withdog.subscription.application;

import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.domain.AiScanUsage;
import com.example.withdog.subscription.domain.AiScanUsageRepository;
import com.example.withdog.subscription.domain.Subscription;
import com.example.withdog.subscription.domain.SubscriptionRepository;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final AiScanUsageRepository aiScanUsageRepository;
    private final UserRepository userRepository;
    private final int freeMonthlyScanLimit;

    public SubscriptionService(SubscriptionRepository subscriptionRepository,
                               AiScanUsageRepository aiScanUsageRepository,
                               UserRepository userRepository,
                               @Value("${subscription.free-monthly-scan-limit:5}") int freeMonthlyScanLimit) {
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

    //구독 기간 부여/연장. 결제 검증이 끝난 뒤 호출하는 지점이며, 현재는 관리자 API에서만 호출한다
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

    private boolean isPremium(Long userId, LocalDateTime now) {
        return subscriptionRepository.findByUserId(userId)
                .map(subscription -> subscription.isActive(now))
                .orElse(false);
    }

    private LocalDate monthOf(LocalDateTime now) {
        return now.toLocalDate().withDayOfMonth(1);
    }
}

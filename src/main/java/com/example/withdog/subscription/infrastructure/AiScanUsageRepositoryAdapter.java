package com.example.withdog.subscription.infrastructure;

import com.example.withdog.subscription.domain.AiScanUsage;
import com.example.withdog.subscription.domain.AiScanUsageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

//도메인 포트 AiScanUsageRepository의 Spring Data JPA 구현 (저장 기술이 바뀌면 이 어댑터만 교체한다)
@Repository
@RequiredArgsConstructor
public class AiScanUsageRepositoryAdapter implements AiScanUsageRepository {

    private final AiScanUsageJpaRepository aiScanUsageJpaRepository;

    @Override
    public AiScanUsage save(AiScanUsage aiScanUsage) {
        return aiScanUsageJpaRepository.save(aiScanUsage);
    }

    @Override
    public Optional<AiScanUsage> findByUserIdAndUsageMonth(Long userId, LocalDate usageMonth) {
        return aiScanUsageJpaRepository.findByUserIdAndUsageMonth(userId, usageMonth);
    }
}

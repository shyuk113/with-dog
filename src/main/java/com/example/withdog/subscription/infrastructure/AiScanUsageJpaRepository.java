package com.example.withdog.subscription.infrastructure;

import com.example.withdog.subscription.domain.AiScanUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

//Spring Data JPA 구현 기술. 서비스는 이 인터페이스가 아니라 domain의 AiScanUsageRepository에 의존한다
public interface AiScanUsageJpaRepository extends JpaRepository<AiScanUsage, Long> {

    Optional<AiScanUsage> findByUserIdAndUsageMonth(Long userId, LocalDate usageMonth);
}

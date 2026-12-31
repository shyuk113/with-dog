package com.example.withdog.subscription.infrastructure;

import com.example.withdog.subscription.domain.Purchase;
import com.example.withdog.subscription.domain.Store;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

//Spring Data JPA 구현 기술. 서비스는 이 인터페이스가 아니라 domain의 PurchaseRepository에 의존한다
public interface PurchaseJpaRepository extends JpaRepository<Purchase, Long> {

    Optional<Purchase> findByStoreAndTransactionKey(Store store, String transactionKey);

    List<Purchase> findAllByUserId(Long userId);
}

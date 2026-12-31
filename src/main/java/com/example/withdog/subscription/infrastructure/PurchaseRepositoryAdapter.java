package com.example.withdog.subscription.infrastructure;

import com.example.withdog.subscription.domain.Purchase;
import com.example.withdog.subscription.domain.PurchaseRepository;
import com.example.withdog.subscription.domain.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

//도메인 포트 PurchaseRepository의 Spring Data JPA 구현 (저장 기술이 바뀌면 이 어댑터만 교체한다)
@Repository
@RequiredArgsConstructor
public class PurchaseRepositoryAdapter implements PurchaseRepository {

    private final PurchaseJpaRepository purchaseJpaRepository;

    @Override
    public Purchase save(Purchase purchase) {
        return purchaseJpaRepository.save(purchase);
    }

    @Override
    public Optional<Purchase> findByStoreAndTransactionKey(Store store, String transactionKey) {
        return purchaseJpaRepository.findByStoreAndTransactionKey(store, transactionKey);
    }

    @Override
    public List<Purchase> findAllByUserId(Long userId) {
        return purchaseJpaRepository.findAllByUserId(userId);
    }
}

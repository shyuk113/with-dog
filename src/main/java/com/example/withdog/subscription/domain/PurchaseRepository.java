package com.example.withdog.subscription.domain;

import java.util.List;
import java.util.Optional;

//Purchase 저장소 포트: 서비스는 저장 기술(JPA 등)을 모르고 이 인터페이스에만 의존한다
//구현은 infrastructure의 PurchaseRepositoryAdapter가 담당한다
public interface PurchaseRepository {

    Purchase save(Purchase purchase);

    Optional<Purchase> findByStoreAndTransactionKey(Store store, String transactionKey);

    List<Purchase> findAllByUserId(Long userId);
}

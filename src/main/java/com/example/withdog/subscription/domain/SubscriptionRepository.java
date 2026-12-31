package com.example.withdog.subscription.domain;

import java.util.Optional;

//Subscription 저장소 포트: 서비스는 저장 기술(JPA 등)을 모르고 이 인터페이스에만 의존한다
//구현은 infrastructure의 SubscriptionRepositoryAdapter가 담당한다
public interface SubscriptionRepository {

    Subscription save(Subscription subscription);

    Optional<Subscription> findByUserId(Long userId);
}

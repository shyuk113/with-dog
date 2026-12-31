package com.example.withdog.subscription.domain;

import com.example.withdog.global.BaseEntity;
import com.example.withdog.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

//스토어에서 검증된 구독 구매 1건. 같은 구매를 여러 계정에서 재사용하지 못하도록 구매와 유저를 묶어 둔다
@Entity
@Getter
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"store", "transaction_key"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Purchase extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Store store;

    //스토어의 구매 식별자(구글: purchaseToken, 애플: originalTransactionId)의 SHA-256 해시
    //구글 purchaseToken은 길이가 길어 유니크 인덱스에 그대로 넣을 수 없으므로 해시로 저장한다
    @Column(name = "transaction_key", nullable = false, length = 64)
    private String transactionKey;

    @Column(nullable = false)
    private String productId;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    private Purchase(User user, Store store, String transactionKey, String productId, LocalDateTime expiresAt) {
        this.user = user;
        this.store = store;
        this.transactionKey = transactionKey;
        this.productId = productId;
        this.expiresAt = expiresAt;
    }

    public static Purchase record(User user, Store store, String transactionKey, String productId, LocalDateTime expiresAt) {
        return new Purchase(user, store, transactionKey, productId, expiresAt);
    }

    public boolean isOwnedBy(Long userId) {
        return user.getId().equals(userId);
    }

    //자동 갱신/복원으로 같은 구매를 다시 검증했을 때 최신 상태로 갱신
    public void renew(String productId, LocalDateTime expiresAt) {
        this.productId = productId;
        this.expiresAt = expiresAt;
    }
}

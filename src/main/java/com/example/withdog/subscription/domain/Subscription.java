package com.example.withdog.subscription.domain;

import com.example.withdog.global.BaseEntity;
import com.example.withdog.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

//유저의 구독 상태. 유저당 한 행만 둔다
//구독 기간의 출처는 두 가지(관리자 부여, 스토어 구매)이고, 둘 중 더 늦은 시각이 실제 만료 시각(expiresAt)이 된다
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Subscription extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    //실제 만료 시각. 구독 여부는 이 값만 보고 판단한다
    @Column(nullable = false)
    private LocalDateTime expiresAt;

    //관리자가 부여한 기간의 만료 시각 (부여한 적 없으면 null)
    //구매가 환불되어 구매 쪽 만료 시각이 당겨져도 이 기간은 유지되어야 하므로 따로 보관한다
    private LocalDateTime grantedUntil;

    private Subscription(User user, LocalDateTime expiresAt, LocalDateTime grantedUntil) {
        this.user = user;
        this.expiresAt = expiresAt;
        this.grantedUntil = grantedUntil;
    }

    //관리자 부여로 시작
    public static Subscription start(User user, LocalDateTime now, int days) {
        LocalDateTime grantedUntil = now.plusDays(days);
        return new Subscription(user, grantedUntil, grantedUntil);
    }

    //스토어 구매로 시작
    public static Subscription startUntil(User user, LocalDateTime purchaseExpiresAt) {
        return new Subscription(user, purchaseExpiresAt, null);
    }

    //관리자 부여: 남은 기간이 있으면 그 뒤에 이어 붙이고, 이미 만료됐으면 지금부터 다시 시작한다
    public void extend(LocalDateTime now, int days) {
        LocalDateTime base = isActive(now) ? expiresAt : now;
        this.grantedUntil = base.plusDays(days);
        this.expiresAt = grantedUntil;
    }

    //유저의 구매들 중 가장 늦은 만료 시각을 반영해 실제 만료 시각을 다시 계산한다
    //갱신되면 늘어나고, 환불/해지로 구매 만료 시각이 당겨지면 줄어든다 (관리자 부여 기간보다 짧아지지는 않는다)
    public void applyPurchaseExpiry(LocalDateTime latestPurchaseExpiresAt) {
        if (latestPurchaseExpiresAt == null) {
            return;
        }
        boolean grantIsLater = grantedUntil != null && grantedUntil.isAfter(latestPurchaseExpiresAt);
        this.expiresAt = grantIsLater ? grantedUntil : latestPurchaseExpiresAt;
    }

    public boolean isActive(LocalDateTime now) {
        return expiresAt.isAfter(now);
    }
}

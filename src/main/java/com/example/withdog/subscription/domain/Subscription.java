package com.example.withdog.subscription.domain;

import com.example.withdog.global.BaseEntity;
import com.example.withdog.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

//유저의 구독 상태. 유저당 한 행만 두고 만료 시각을 연장하는 방식으로 관리한다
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

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    private Subscription(User user, LocalDateTime expiresAt) {
        this.user = user;
        this.expiresAt = expiresAt;
    }

    public static Subscription start(User user, LocalDateTime now, int days) {
        return new Subscription(user, now.plusDays(days));
    }

    public static Subscription startUntil(User user, LocalDateTime expiresAt) {
        return new Subscription(user, expiresAt);
    }

    //스토어가 알려준 만료 시각까지 구독을 유지한다. 이미 더 긴 기간이 남아 있으면 줄이지 않는다
    public void activateUntil(LocalDateTime expiresAt) {
        if (expiresAt.isAfter(this.expiresAt)) {
            this.expiresAt = expiresAt;
        }
    }

    //남은 기간이 있으면 그 뒤에 이어 붙이고, 이미 만료됐으면 지금부터 다시 시작한다
    public void extend(LocalDateTime now, int days) {
        LocalDateTime base = isActive(now) ? expiresAt : now;
        this.expiresAt = base.plusDays(days);
    }

    public boolean isActive(LocalDateTime now) {
        return expiresAt.isAfter(now);
    }
}

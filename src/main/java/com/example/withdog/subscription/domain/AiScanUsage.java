package com.example.withdog.subscription.domain;

import com.example.withdog.global.BaseEntity;
import com.example.withdog.user.domain.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

//유저의 월별 AI 스캔(OCR) 사용 횟수. 약 봉투 스캔과 사료/간식 스캔이 같은 횟수를 공유한다
@Entity
@Getter
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "usage_month"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiScanUsage extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    //해당 월의 1일
    @Column(name = "usage_month", nullable = false)
    private LocalDate usageMonth;

    @Column(nullable = false)
    private int usedCount;

    private AiScanUsage(User user, LocalDate usageMonth) {
        this.user = user;
        this.usageMonth = usageMonth;
        this.usedCount = 0;
    }

    public static AiScanUsage start(User user, LocalDate usageMonth) {
        return new AiScanUsage(user, usageMonth);
    }

    public boolean hasReached(int limit) {
        return usedCount >= limit;
    }

    public void increase() {
        this.usedCount++;
    }
}

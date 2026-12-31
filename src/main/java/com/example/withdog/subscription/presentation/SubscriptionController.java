package com.example.withdog.subscription.presentation;

import com.example.withdog.subscription.application.SubscriptionService;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/subscription")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    //내 구독 상태와 이번 달 AI 스캔 잔여 횟수 조회 (스캔 화면 진입 시 남은 횟수 표시/구독 유도용)
    @GetMapping
    public ResponseEntity<SubscriptionStatusResponse> getStatus(@AuthenticationPrincipal Long userId) {
        return ResponseEntity.ok(subscriptionService.getStatus(userId));
    }
}

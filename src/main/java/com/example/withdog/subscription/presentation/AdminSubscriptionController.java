package com.example.withdog.subscription.presentation;

import com.example.withdog.subscription.application.SubscriptionService;
import com.example.withdog.subscription.application.dto.GrantSubscriptionRequest;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

//관리자 전용 (/api/admin/** 은 SecurityConfig에서 ADMIN 권한만 허용)
@RestController
@RequestMapping("/api/admin/users/{userId}/subscription")
@RequiredArgsConstructor
public class AdminSubscriptionController {

    private final SubscriptionService subscriptionService;

    //유저에게 구독 기간을 부여/연장. 결제 연동 전까지 구독을 활성화하는 유일한 경로
    @PostMapping
    public ResponseEntity<SubscriptionStatusResponse> grant(@PathVariable Long userId,
                                                             @Valid @RequestBody GrantSubscriptionRequest request) {
        return ResponseEntity.ok(subscriptionService.grant(userId, request.days()));
    }
}

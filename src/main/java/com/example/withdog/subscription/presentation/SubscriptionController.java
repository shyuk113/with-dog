package com.example.withdog.subscription.presentation;

import com.example.withdog.subscription.application.PurchaseService;
import com.example.withdog.subscription.application.SubscriptionService;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.application.dto.VerifyPurchaseRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/subscription")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final PurchaseService purchaseService;

    //내 구독 상태와 이번 달 AI 스캔 잔여 횟수 조회 (스캔 화면 진입 시 남은 횟수 표시/구독 유도용)
    @GetMapping
    public ResponseEntity<SubscriptionStatusResponse> getStatus(@AuthenticationPrincipal Long userId) {
        return ResponseEntity.ok(subscriptionService.getStatus(userId));
    }

    //인앱결제 검증 -> 구독 활성화. 결제 직후뿐 아니라 자동 갱신 후, 구매 복원 시에도 같은 API를 호출한다
    @PostMapping("/purchases")
    public ResponseEntity<SubscriptionStatusResponse> verifyPurchase(@AuthenticationPrincipal Long userId,
                                                                      @Valid @RequestBody VerifyPurchaseRequest request) {
        return ResponseEntity.ok(purchaseService.verifyAndActivate(userId, request));
    }
}

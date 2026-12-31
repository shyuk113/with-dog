package com.example.withdog.subscription.presentation;

import com.example.withdog.subscription.application.StoreNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

//스토어 서버가 호출하는 웹훅. 로그인 토큰 대신 URL의 token 파라미터(iap.webhook-secret)로 확인한다
//본문 형식이 잘못돼도 스토어가 무한 재전송하지 않도록 원문(String)으로 받아 서비스에서 해석한다
@RestController
@RequestMapping("/api/webhooks/iap")
@RequiredArgsConstructor
public class StoreNotificationController {

    private final StoreNotificationService storeNotificationService;

    //구글 플레이 실시간 개발자 알림 (Cloud Pub/Sub push 구독의 엔드포인트로 등록)
    @PostMapping("/google")
    public ResponseEntity<Void> google(@RequestParam(required = false) String token, @RequestBody String body) {
        storeNotificationService.handleGoogle(token, body);
        return ResponseEntity.noContent().build();
    }

    //App Store Server Notifications V2 (App Store Connect의 서버 알림 URL로 등록)
    @PostMapping("/apple")
    public ResponseEntity<Void> apple(@RequestParam(required = false) String token, @RequestBody String body) {
        storeNotificationService.handleApple(token, body);
        return ResponseEntity.noContent().build();
    }
}

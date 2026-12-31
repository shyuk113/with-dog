package com.example.withdog.subscription.infrastructure.iap;

import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;

import java.security.PrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

//구글 서비스 계정으로 Android Publisher API용 OAuth2 액세스 토큰을 발급받는다
//서비스 계정 개인키로 서명한 JWT를 토큰 엔드포인트에 보내 액세스 토큰으로 교환하는 방식 (JWT Bearer grant)
@Component
@Profile("!local")
public class GoogleAccessTokenProvider {

    static final String SCOPE = "https://www.googleapis.com/auth/androidpublisher";
    private static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:jwt-bearer";
    //만료 직전의 토큰을 쓰다가 호출 도중 만료되지 않도록 여유를 둔다
    private static final Duration EXPIRY_MARGIN = Duration.ofSeconds(60);

    private final WebClient iapWebClient;
    private final String tokenUri;
    private final String serviceAccountEmail;
    private final String privateKeyPem;

    private PrivateKey privateKey;
    private String cachedToken;
    private Instant cachedTokenExpiresAt = Instant.EPOCH;

    public GoogleAccessTokenProvider(WebClient iapWebClient,
                                     @Value("${iap.google.token-uri:https://oauth2.googleapis.com/token}") String tokenUri,
                                     @Value("${iap.google.service-account-email:}") String serviceAccountEmail,
                                     @Value("${iap.google.private-key:}") String privateKeyPem) {
        this.iapWebClient = iapWebClient;
        this.tokenUri = tokenUri;
        this.serviceAccountEmail = serviceAccountEmail;
        this.privateKeyPem = privateKeyPem;
    }

    //액세스 토큰은 약 1시간 유효하므로 만료 전까지 재사용한다
    public synchronized String getAccessToken() {
        Instant now = Instant.now();
        if (cachedToken != null && now.isBefore(cachedTokenExpiresAt)) {
            return cachedToken;
        }
        if (!StringUtils.hasText(serviceAccountEmail) || !StringUtils.hasText(privateKeyPem)) {
            throw new IllegalStateException("구글 서비스 계정 설정(iap.google.service-account-email, iap.google.private-key)이 없습니다.");
        }
        if (privateKey == null) {
            privateKey = PemKeys.parsePkcs8(privateKeyPem, "RSA");
        }

        Map<String, Object> response = iapWebClient.post()
                .uri(tokenUri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData("grant_type", GRANT_TYPE)
                        .with("assertion", createAssertion(serviceAccountEmail, privateKey, tokenUri, now)))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .timeout(Duration.ofSeconds(5))
                .block();

        if (response == null || !(response.get("access_token") instanceof String accessToken)) {
            throw new IllegalStateException("구글 액세스 토큰 응답이 올바르지 않습니다.");
        }
        long expiresInSeconds = response.get("expires_in") instanceof Number n ? n.longValue() : 3600;
        cachedToken = accessToken;
        cachedTokenExpiresAt = now.plusSeconds(expiresInSeconds).minus(EXPIRY_MARGIN);
        return cachedToken;
    }

    static String createAssertion(String serviceAccountEmail, PrivateKey privateKey, String tokenUri, Instant now) {
        return Jwts.builder()
                .issuer(serviceAccountEmail)
                .claim("scope", SCOPE)
                .audience().single(tokenUri)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(30))))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }
}

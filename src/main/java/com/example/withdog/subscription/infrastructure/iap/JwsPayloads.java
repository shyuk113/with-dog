package com.example.withdog.subscription.infrastructure.iap;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.Base64;
import java.util.Map;

//JWS(header.payload.signature)의 payload만 읽는다. 서명은 검증하지 않는다
//그래서 여기서 읽은 값은 "어떤 구매를 다시 조회할지" 알아내는 용도로만 쓰고, 구독 상태는 반드시 스토어에 다시 조회해서 정한다
public final class JwsPayloads {

    private JwsPayloads() {
    }

    public static Map<String, Object> decode(String jws, ObjectMapper objectMapper) {
        String[] parts = jws.split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("JWS 형식이 아닙니다.");
        }
        byte[] payload = Base64.getUrlDecoder().decode(parts[1]);
        return objectMapper.readValue(payload, new TypeReference<Map<String, Object>>() {});
    }
}

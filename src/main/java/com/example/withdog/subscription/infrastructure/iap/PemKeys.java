package com.example.withdog.subscription.infrastructure.iap;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

//환경변수로 주입한 PEM(PKCS#8) 개인키 파싱
final class PemKeys {

    private PemKeys() {
    }

    //algorithm: 구글 서비스 계정 키는 "RSA", 애플 .p8 키는 "EC"
    //환경변수에 한 줄로 넣느라 줄바꿈이 "\n" 문자열로 들어온 경우도 처리한다
    static PrivateKey parsePkcs8(String pem, String algorithm) {
        String base64 = pem.replace("\\n", "\n")
                .replaceAll("-----[A-Z ]+-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] der = Base64.getDecoder().decode(base64);
            return KeyFactory.getInstance(algorithm).generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            throw new IllegalStateException("인앱결제 검증용 개인키를 읽을 수 없습니다. PKCS#8 PEM 형식인지 확인하세요.", e);
        }
    }
}

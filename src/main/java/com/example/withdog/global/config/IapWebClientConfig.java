package com.example.withdog.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;

@Configuration
public class IapWebClientConfig {

    //인앱결제 검증(구글 플레이/앱스토어 서버 API) 전용 커넥션 풀
    //스토어가 느려져도 톰캣 스레드가 무한정 쌓이지 않도록 동시 호출 수를 제한한다
    //호출 대상 호스트가 여러 개라 baseUrl 없이 만들고, 클라이언트에서 전체 URL을 지정한다
    @Bean
    public WebClient iapWebClient() {
        ConnectionProvider connectionProvider = ConnectionProvider.builder("iap-client-pool")
                .maxConnections(20)
                .pendingAcquireMaxCount(50)
                .pendingAcquireTimeout(Duration.ofSeconds(3))
                .build();

        HttpClient httpClient = HttpClient.create(connectionProvider)
                .responseTimeout(Duration.ofSeconds(5));

        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}

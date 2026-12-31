package com.example.withdog.route.infrastructure;

import com.example.withdog.route.domain.RouteStep;
import com.example.withdog.route.infrastructure.dto.TmapPedestrianResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
@Profile("!local")
public class TmapRouteClient implements RouteClient {

    //Tmap 보행자 경로가 받는 경유지 최대 개수
    static final int MAX_PASS_POINTS = 5;
    //searchOption: 0 = 추천 경로, 30 = 최단거리 + 계단 제외
    private static final int OPTION_RECOMMENDED = 0;
    private static final int OPTION_AVOID_STAIRS = 30;
    //출발지와 도착지가 같은 순환 코스는 도착지를 약 11m 옮겨서 요청한다
    private static final double LOOP_END_OFFSET_DEGREES = 0.0001;

    private final WebClient routeWebClient;

    @Value("${route.app-key}")
    private String appKey;

    @Override
    public List<RouteStep> getWalkingRoute(List<RouteStep> wayPoints, boolean avoidStairs) {
        if (wayPoints == null || wayPoints.size() < 2) {
            return List.of();
        }

        RouteStep start = wayPoints.get(0);
        RouteStep end = wayPoints.get(wayPoints.size() - 1);
        boolean loop = start.equals(end);

        try {
            TmapPedestrianResponse response = routeWebClient.post()
                    .uri("/tmap/routes/pedestrian?version=1")
                    .header("appKey", appKey)
                    .bodyValue(toRequestBody(wayPoints, avoidStairs))
                    .retrieve()
                    .bodyToMono(TmapPedestrianResponse.class)
                    .timeout(Duration.ofSeconds(3))
                    .block();

            if (response == null || response.features() == null) {
                return List.of();
            }

            List<RouteStep> route = new ArrayList<>();
            for (TmapPedestrianResponse.Feature feature : response.features()) {
                if (!"LineString".equals(feature.geometry().type())) continue;
                for (JsonNode point : feature.geometry().coordinates()) {
                    route.add(new RouteStep(point.get(1).asDouble(), point.get(0).asDouble()));
                }
            }
            if (loop && !route.isEmpty()) {
                route.add(start);
            }
            return route;
        } catch (Exception e) {
            log.error("Tmap 경로 조회 실패:{}", e.getMessage(), e);
            return List.of();
        }
    }

    static Map<String, Object> toRequestBody(List<RouteStep> wayPoints, boolean avoidStairs) {
        RouteStep start = wayPoints.get(0);
        RouteStep end = wayPoints.get(wayPoints.size() - 1);
        //출발지와 도착지가 같으면 Tmap이 경로를 만들지 못할 수 있어 도착지를 살짝 옮긴다
        double endLat = start.equals(end) ? end.lat() + LOOP_END_OFFSET_DEGREES : end.lat();

        Map<String, Object> body = new HashMap<>();
        body.put("startX", start.lon());
        body.put("startY", start.lat());
        body.put("endX", end.lon());
        body.put("endY", endLat);
        body.put("startName", "출발");
        body.put("endName", "도착");
        body.put("searchOption", avoidStairs ? OPTION_AVOID_STAIRS : OPTION_RECOMMENDED);

        List<RouteStep> passPoints = limitPassPoints(wayPoints.subList(1, wayPoints.size() - 1));
        if (!passPoints.isEmpty()) {
            body.put("passList", passPoints.stream()
                    .map(w -> w.lon() + "," + w.lat())
                    .collect(Collectors.joining("_")));
        }
        return body;
    }

    //경유지가 한도를 넘으면 전체 구간에서 고르게 골라 낸다
    static List<RouteStep> limitPassPoints(List<RouteStep> passPoints) {
        if (passPoints.size() <= MAX_PASS_POINTS) {
            return passPoints;
        }
        List<RouteStep> picked = new ArrayList<>();
        for (int i = 0; i < MAX_PASS_POINTS; i++) {
            int index = (int) Math.round((double) i * (passPoints.size() - 1) / (MAX_PASS_POINTS - 1));
            picked.add(passPoints.get(index));
        }
        return picked;
    }
}

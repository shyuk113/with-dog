package com.example.withdog.route.application;

import com.example.withdog.route.domain.LoopCoursePlanner;
import com.example.withdog.route.domain.RouteStep;
import com.example.withdog.route.infrastructure.RouteClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RouteService {

    //길을 따라 걸으면 직선보다 길어지는 비율의 초기 추정치
    private static final double DETOUR_FACTOR = 1.3;
    //실제 경로 길이가 목표와 이 비율 이상 어긋나면 경유지 크기를 조정해 한 번 더 조회한다
    private static final double DISTANCE_TOLERANCE = 0.2;
    private static final double MIN_SCALE = 0.5;
    private static final double MAX_SCALE = 2.0;

    private final RouteClient routeClient;

    public List<RouteStep> getWalkingRoute(List<RouteStep> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return waypoints == null ? List.of() : waypoints;
        }
        List<RouteStep> route = routeClient.getWalkingRoute(waypoints, false);
        return route.isEmpty() ? waypoints : route;
    }

    //start에서 출발해 start로 돌아오는 약 targetKm 길이의 산책 경로
    //경로 조회에 실패하면 경유지를 직선으로 이은 코스를 돌려준다
    public List<RouteStep> getLoopRoute(RouteStep start, double targetKm, double bearingDeg, boolean avoidStairs) {
        if (targetKm <= 0) {
            return List.of(start);
        }

        double straightLoopKm = targetKm / DETOUR_FACTOR;
        List<RouteStep> waypoints = LoopCoursePlanner.plan(start, straightLoopKm, bearingDeg);
        List<RouteStep> route = routeClient.getWalkingRoute(waypoints, avoidStairs);
        if (route.isEmpty()) {
            return waypoints;
        }

        double actualKm = LoopCoursePlanner.lengthKm(route);
        if (actualKm <= 0 || isCloseEnough(actualKm, targetKm)) {
            return route;
        }

        //외부 API 호출량을 묶어 두기 위해 보정은 한 번만 한다
        double scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, targetKm / actualKm));
        List<RouteStep> adjusted = routeClient.getWalkingRoute(
                LoopCoursePlanner.plan(start, straightLoopKm * scale, bearingDeg), avoidStairs);
        if (adjusted.isEmpty()) {
            return route;
        }

        double adjustedKm = LoopCoursePlanner.lengthKm(adjusted);
        return Math.abs(adjustedKm - targetKm) < Math.abs(actualKm - targetKm) ? adjusted : route;
    }

    private boolean isCloseEnough(double actualKm, double targetKm) {
        return Math.abs(actualKm - targetKm) <= targetKm * DISTANCE_TOLERANCE;
    }
}

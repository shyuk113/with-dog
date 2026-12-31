package com.example.withdog.route.infrastructure;

import com.example.withdog.route.domain.RouteStep;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Profile("local")
public class MockRouteClient implements RouteClient {

    //경유지를 직선으로 이은 경로를 그대로 돌려준다
    @Override
    public List<RouteStep> getWalkingRoute(List<RouteStep> waypoints, boolean avoidStairs) {
        return waypoints;
    }
}

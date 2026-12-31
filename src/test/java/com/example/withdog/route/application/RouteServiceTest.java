package com.example.withdog.route.application;

import com.example.withdog.route.domain.LoopCoursePlanner;
import com.example.withdog.route.domain.RouteStep;
import com.example.withdog.route.infrastructure.RouteClient;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RouteServiceTest {

    private static final RouteStep START = new RouteStep(37.5665, 126.9780);

    //호출된 경유지를 기록하고, 정해 둔 방식으로 경로를 돌려주는 가짜 클라이언트
    private static class FakeRouteClient implements RouteClient {
        final List<List<RouteStep>> calls = new ArrayList<>();
        final List<Boolean> avoidStairsCalls = new ArrayList<>();
        boolean fail;
        int failFromCall = Integer.MAX_VALUE;

        @Override
        public List<RouteStep> getWalkingRoute(List<RouteStep> wayPoints, boolean avoidStairs) {
            calls.add(wayPoints);
            avoidStairsCalls.add(avoidStairs);
            if (fail || calls.size() >= failFromCall) {
                return List.of();
            }
            return wayPoints;
        }
    }

    @Test
    void 순환_코스는_출발지에서_시작해_출발지로_돌아온다() {
        FakeRouteClient client = new FakeRouteClient();
        RouteService routeService = new RouteService(client);

        List<RouteStep> route = routeService.getLoopRoute(START, 2.0, 0, false);

        assertThat(route.get(0)).isEqualTo(START);
        assertThat(route.get(route.size() - 1)).isEqualTo(START);
    }

    @Test
    void 실제_경로가_목표_거리와_많이_다르면_경유지를_조정해_한_번_더_조회한다() {
        //직선으로 잇는 가짜 클라이언트는 첫 조회에서 목표보다 짧은 경로를 준다
        FakeRouteClient client = new FakeRouteClient();
        RouteService routeService = new RouteService(client);

        List<RouteStep> route = routeService.getLoopRoute(START, 2.0, 0, false);

        assertThat(client.calls).hasSize(2);
        assertThat(LoopCoursePlanner.lengthKm(route)).isCloseTo(2.0, within(0.01));
    }

    @Test
    void 경로_조회에_실패하면_경유지를_이은_코스를_돌려준다() {
        FakeRouteClient client = new FakeRouteClient();
        client.fail = true;
        RouteService routeService = new RouteService(client);

        List<RouteStep> route = routeService.getLoopRoute(START, 2.0, 0, false);

        assertThat(client.calls).hasSize(1); // 실패한 조회는 다시 시도하지 않는다
        assertThat(route).hasSize(5);
        assertThat(route.get(0)).isEqualTo(START);
        assertThat(route.get(4)).isEqualTo(START);
    }

    @Test
    void 보정_조회가_실패하면_첫_번째_경로를_쓴다() {
        FakeRouteClient client = new FakeRouteClient();
        client.failFromCall = 2;
        RouteService routeService = new RouteService(client);

        List<RouteStep> route = routeService.getLoopRoute(START, 2.0, 0, false);

        assertThat(client.calls).hasSize(2);
        assertThat(route).isEqualTo(client.calls.get(0));
    }

    @Test
    void 방향을_바꾸면_다른_코스가_나온다() {
        RouteService routeService = new RouteService(new FakeRouteClient());

        List<RouteStep> north = routeService.getLoopRoute(START, 2.0, 0, false);
        List<RouteStep> south = routeService.getLoopRoute(START, 2.0, 180, false);

        assertThat(north.get(2).lat()).isGreaterThan(START.lat());
        assertThat(south.get(2).lat()).isLessThan(START.lat());
    }

    @Test
    void 계단_제외_여부를_경로_조회에_전달한다() {
        FakeRouteClient client = new FakeRouteClient();
        RouteService routeService = new RouteService(client);

        routeService.getLoopRoute(START, 2.0, 0, true);

        assertThat(client.avoidStairsCalls).containsOnly(true);
    }

    @Test
    void 거리가_0_이하면_경로를_조회하지_않는다() {
        FakeRouteClient client = new FakeRouteClient();
        RouteService routeService = new RouteService(client);

        assertThat(routeService.getLoopRoute(START, 0, 0, false)).containsExactly(START);
        assertThat(client.calls).isEmpty();
    }
}

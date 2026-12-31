package com.example.withdog.route.infrastructure;

import com.example.withdog.route.domain.RouteStep;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TmapRouteClientTest {

    @Test
    void 경유지는_경도_위도_순서로_밑줄로_이어_보낸다() {
        Map<String, Object> body = TmapRouteClient.toRequestBody(List.of(
                new RouteStep(37.50, 127.00), new RouteStep(37.51, 127.01), new RouteStep(37.52, 127.02), new RouteStep(37.53, 127.03)), false);

        assertThat(body.get("startX")).isEqualTo(127.00);
        assertThat(body.get("startY")).isEqualTo(37.50);
        assertThat(body.get("endX")).isEqualTo(127.03);
        assertThat(body.get("endY")).isEqualTo(37.53);
        assertThat(body.get("passList")).isEqualTo("127.01,37.51_127.02,37.52");
        assertThat(body.get("searchOption")).isEqualTo(0);
    }

    @Test
    void 경유지가_없으면_passList를_보내지_않는다() {
        Map<String, Object> body = TmapRouteClient.toRequestBody(List.of(new RouteStep(37.50, 127.00), new RouteStep(37.51, 127.01)), false);

        assertThat(body).doesNotContainKey("passList");
    }

    @Test
    void 계단을_피해야_하면_계단_제외_옵션으로_요청한다() {
        Map<String, Object> body = TmapRouteClient.toRequestBody(List.of(new RouteStep(37.50, 127.00), new RouteStep(37.51, 127.01)), true);

        assertThat(body.get("searchOption")).isEqualTo(30);
    }

    @Test
    void 출발지와_도착지가_같으면_도착지를_조금_옮겨_요청한다() {
        RouteStep start = new RouteStep(37.50, 127.00);
        Map<String, Object> body = TmapRouteClient.toRequestBody(List.of(start, new RouteStep(37.51, 127.01), start), false);

        assertThat(body.get("endX")).isEqualTo(127.00);
        assertThat((double) body.get("endY")).isGreaterThan(37.50).isLessThan(37.5002);
    }

    @Test
    void 경유지가_한도를_넘으면_처음과_끝을_포함해_고르게_5개만_남긴다() {
        List<RouteStep> passPoints = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            passPoints.add(new RouteStep(37.0 + i, 127.0));
        }

        List<RouteStep> limited = TmapRouteClient.limitPassPoints(passPoints);

        assertThat(limited).extracting(RouteStep::lat).containsExactly(37.0, 39.0, 41.0, 43.0, 45.0);
    }
}

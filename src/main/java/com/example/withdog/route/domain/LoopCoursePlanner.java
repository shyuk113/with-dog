package com.example.withdog.route.domain;

import java.util.List;

//출발지로 되돌아오는 순환 코스의 경유지를 만든다. 실제 걷는 길은 경로 API가 이 지점들을 이어서 만든다
public final class LoopCoursePlanner {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private LoopCoursePlanner() {
    }

    //출발지를 한 꼭짓점으로 하는 정사각형 코스: 직선으로 이었을 때 둘레가 straightLoopKm가 된다
    //bearingDeg는 출발지에서 코스 중심을 바라보는 방위(북쪽 0도, 시계 방향)로, 값을 바꾸면 다른 방향의 코스가 나온다
    public static List<RouteStep> plan(RouteStep start, double straightLoopKm, double bearingDeg) {
        double radiusKm = straightLoopKm / (4 * Math.sqrt(2));
        RouteStep center = move(start, bearingDeg, radiusKm);

        return List.of(
                start,
                move(center, bearingDeg + 270, radiusKm),
                move(center, bearingDeg, radiusKm),
                move(center, bearingDeg + 90, radiusKm),
                start
        );
    }

    public static double lengthKm(List<RouteStep> route) {
        double total = 0;
        for (int i = 1; i < route.size(); i++) {
            total += distanceKm(route.get(i - 1), route.get(i));
        }
        return total;
    }

    static double distanceKm(RouteStep a, RouteStep b) {
        double lat1 = Math.toRadians(a.lat());
        double lat2 = Math.toRadians(b.lat());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(b.lon() - a.lon());

        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    //from에서 bearingDeg 방향으로 distanceKm만큼 떨어진 지점
    static RouteStep move(RouteStep from, double bearingDeg, double distanceKm) {
        double angular = distanceKm / EARTH_RADIUS_KM;
        double bearing = Math.toRadians(bearingDeg);
        double lat1 = Math.toRadians(from.lat());
        double lon1 = Math.toRadians(from.lon());

        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(angular)
                + Math.cos(lat1) * Math.sin(angular) * Math.cos(bearing));
        double lon2 = lon1 + Math.atan2(
                Math.sin(bearing) * Math.sin(angular) * Math.cos(lat1),
                Math.cos(angular) - Math.sin(lat1) * Math.sin(lat2));

        return new RouteStep(Math.toDegrees(lat2), Math.toDegrees(lon2));
    }
}

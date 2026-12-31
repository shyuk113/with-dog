package com.example.withdog.route.infrastructure;

import com.example.withdog.route.domain.RouteStep;

import java.util.List;

public interface RouteClient {

    //wayPoints(2개 이상)를 순서대로 잇는 보행 경로. 조회에 실패하면 빈 목록을 돌려준다
    List<RouteStep> getWalkingRoute(List<RouteStep> wayPoints, boolean avoidStairs);
}

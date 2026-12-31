package com.example.withdog.recommend.application;

import com.example.withdog.dog.domain.Dog;
import com.example.withdog.dog.domain.DogRepository;
import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.recommend.application.dto.RecommendResponse;
import com.example.withdog.recommend.domain.FeatureVector;
import com.example.withdog.recommend.domain.RecommendResult;
import com.example.withdog.recommend.infrastructure.ai.AiModelClient;
import com.example.withdog.route.application.RouteService;
import com.example.withdog.route.domain.RouteStep;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import com.example.withdog.weather.application.WeatherService;
import com.example.withdog.weather.domain.WeatherInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RecommendService {

    private final AiModelClient aiModelClient;
    private final DogRepository dogRepository;
    private final RecommendFilterService recommendFilterService;
    private final RecommendCacheService recommendCacheService;
    private final WeatherService weatherService;
    private final UserRepository userRepository;
    private final RouteService routeService;

    public List<RecommendResponse> recommend(Long dogId, Long userId, Double lat, Double lng){
        Dog dog = dogRepository.findByUserIdAndId(userId, dogId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOG_NOT_FOUND));
        User user = userRepository.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        boolean useRegisteredLocation = (lat== null && lng==null);

        if(useRegisteredLocation){
            Optional<List<RecommendResponse>> cached = recommendCacheService.get(dogId);
            if(cached.isPresent()){
                return cached.get();
            }
            if(user.getLatitude() == null || user.getLongitude() == null){
                throw new BusinessException(ErrorCode.LOCATION_REQUIRED);
            }
        }

        double resolvedlat = useRegisteredLocation ? user.getLatitude() : lat;
        double resolvedlon = useRegisteredLocation ? user.getLongitude() : lng;

        WeatherInfo weather = weatherService.getWeather(resolvedlat, resolvedlon);
        FeatureVector fv = FeatureVector.from(dog, resolvedlat, resolvedlon, weather);

        List<RecommendResult> results = aiModelClient.recommend(fv);
        //경로 조회는 외부 API를 쓰므로, 걸러지고 남은 코스에 대해서만 한다
        List<RecommendResult> filtered = recommendFilterService.filter(fv, results);
        List<RecommendResult> withRoute = attachLoopRoutes(filtered, new RouteStep(resolvedlat, resolvedlon),
                recommendFilterService.requiresGentleCourse(fv));
        List<RecommendResponse> responses = withRoute.stream().map(RecommendResponse::from).toList();

        if(useRegisteredLocation){
            recommendCacheService.save(dogId, responses);
        }
        return responses;
    }

    //AI는 위치를 모르고 코스의 거리만 정하므로, 현재 위치에서 그 거리만큼 돌고 오는 경로를 서버가 만든다
    //코스마다 방향을 달리해 서로 다른 길이 나오게 한다
    private List<RecommendResult> attachLoopRoutes(List<RecommendResult> courses, RouteStep start, boolean avoidStairs){
        List<RecommendResult> withRoute = new ArrayList<>();
        for(int i = 0; i < courses.size(); i++){
            RecommendResult r = courses.get(i);
            double bearing = 360.0 * i / courses.size();
            withRoute.add(new RecommendResult(r.courseName(), r.distanceKm(), r.durationMinutes(), r.reason(),
                    routeService.getLoopRoute(start, r.distanceKm(), bearing, avoidStairs)));
        }
        return withRoute;
    }
}

package com.example.withdog.subscription.application;

import com.example.withdog.diet.application.DietService;
import com.example.withdog.diet.domain.FoodType;
import com.example.withdog.dog.domain.Breed;
import com.example.withdog.dog.domain.Dog;
import com.example.withdog.dog.domain.DogRepository;
import com.example.withdog.global.exception.BusinessException;
import com.example.withdog.global.exception.ErrorCode;
import com.example.withdog.medication.application.MedicationService;
import com.example.withdog.subscription.application.dto.SubscriptionStatusResponse;
import com.example.withdog.subscription.domain.Subscription;
import com.example.withdog.subscription.domain.SubscriptionRepository;
import com.example.withdog.user.domain.User;
import com.example.withdog.user.domain.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("local")
@Transactional
class SubscriptionServiceTest {

    @Autowired
    private SubscriptionService subscriptionService;

    @Autowired
    private MedicationService medicationService;

    @Autowired
    private DietService dietService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DogRepository dogRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    @Value("${subscription.free-monthly-scan-limit}")
    private int freeLimit;

    private User user;
    private Long userId;
    private Long dogId;

    @BeforeEach
    void setUp() {
        user = userRepository.save(User.createUserLocal("보호자", "guardian@example.com", "encoded-password", "서울"));
        Dog dog = dogRepository.save(Dog.createDogProfile("콩이", Breed.POODLE, LocalDate.of(2021, 3, 1), 4.2, user));
        userId = user.getId();
        dogId = dog.getId();
    }

    private MockMultipartFile image() {
        return new MockMultipartFile("image", "scan.jpg", "image/jpeg", "fake-image-bytes".getBytes());
    }

    private void useUpFreeScans() {
        for (int i = 0; i < freeLimit; i++) {
            medicationService.scanAndCreate(userId, dogId, image());
        }
    }

    @Test
    void 스캔을_한_적_없는_무료_유저는_무료_횟수가_전부_남아있다() {
        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);

        assertThat(status.premium()).isFalse();
        assertThat(status.premiumExpiresAt()).isNull();
        assertThat(status.freeMonthlyScanLimit()).isEqualTo(freeLimit);
        assertThat(status.usedScansThisMonth()).isZero();
        assertThat(status.remainingFreeScans()).isEqualTo(freeLimit);
    }

    @Test
    void 약봉투_스캔과_사료_스캔은_같은_무료_횟수를_차감한다() {
        medicationService.scanAndCreate(userId, dogId, image());
        dietService.scanFood(dogId, userId, FoodType.SNACK, image());

        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);

        assertThat(status.usedScansThisMonth()).isEqualTo(2);
        assertThat(status.remainingFreeScans()).isEqualTo(freeLimit - 2);
    }

    @Test
    void 무료_횟수를_모두_쓰면_약봉투_스캔과_사료_스캔이_모두_거절된다() {
        useUpFreeScans();

        assertThatThrownBy(() -> medicationService.scanAndCreate(userId, dogId, image()))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.AI_SCAN_LIMIT_EXCEEDED);
        assertThatThrownBy(() -> dietService.scanFood(dogId, userId, FoodType.FOOD, image()))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.AI_SCAN_LIMIT_EXCEEDED);

        assertThat(medicationService.getMedications(userId, dogId)).hasSize(freeLimit);
        assertThat(subscriptionService.getStatus(userId).remainingFreeScans()).isZero();
    }

    @Test
    void 구독_중인_유저는_무료_횟수를_넘겨도_스캔할_수_있다() {
        useUpFreeScans();
        subscriptionService.grant(userId, 30);

        assertThatCode(() -> medicationService.scanAndCreate(userId, dogId, image())).doesNotThrowAnyException();

        SubscriptionStatusResponse status = subscriptionService.getStatus(userId);
        assertThat(status.premium()).isTrue();
        assertThat(status.usedScansThisMonth()).isEqualTo(freeLimit + 1);
        assertThat(status.remainingFreeScans()).isNull();
    }

    @Test
    void 구독이_만료되면_다시_무료_횟수_제한을_받는다() {
        subscriptionRepository.save(Subscription.start(user, LocalDateTime.now().minusDays(40), 30));
        useUpFreeScans();

        assertThat(subscriptionService.getStatus(userId).premium()).isFalse();
        assertThatThrownBy(() -> medicationService.scanAndCreate(userId, dogId, image()))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.AI_SCAN_LIMIT_EXCEEDED);
    }

    @Test
    void 구독_중에_다시_부여하면_남은_기간_뒤에_이어_붙는다() {
        SubscriptionStatusResponse first = subscriptionService.grant(userId, 30);
        SubscriptionStatusResponse second = subscriptionService.grant(userId, 30);

        assertThat(second.premiumExpiresAt()).isEqualTo(first.premiumExpiresAt().plusDays(30));
    }

    @Test
    void 만료된_구독에_다시_부여하면_지금부터_기간이_시작된다() {
        subscriptionRepository.save(Subscription.start(user, LocalDateTime.now().minusDays(40), 30));

        SubscriptionStatusResponse status = subscriptionService.grant(userId, 30);

        assertThat(status.premium()).isTrue();
        assertThat(status.premiumExpiresAt()).isAfter(LocalDateTime.now().plusDays(29));
        assertThat(status.premiumExpiresAt()).isBefore(LocalDateTime.now().plusDays(31));
    }

    @Test
    void 존재하지_않는_유저에게는_구독을_부여할_수_없다() {
        assertThatThrownBy(() -> subscriptionService.grant(-1L, 30))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
    }
}

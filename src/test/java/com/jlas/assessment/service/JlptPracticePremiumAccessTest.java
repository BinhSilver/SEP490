package com.jlas.assessment.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.jlas.assessment.controller.JlptController;
import com.jlas.auth.entity.PremiumPlan;
import com.jlas.auth.entity.Role;
import com.jlas.auth.entity.User;
import com.jlas.auth.repository.PremiumPlanRepository;
import com.jlas.auth.repository.RoleRepository;
import com.jlas.auth.repository.UserRepository;
import com.jlas.auth.security.UserPrincipal;
import com.jlas.billing.entity.Coupon;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:jlpt_practice_premium;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@ContextConfiguration(classes = JlptPracticePremiumAccessTest.JpaConfig.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JlptPracticePremiumAccessTest {
    @Autowired
    private JlptAccessService access;
    @Autowired
    private UserRepository users;
    @Autowired
    private RoleRepository roles;
    @Autowired
    private PremiumPlanRepository plans;

    @Test
    void practiceReadsTheLearnersLazyPremiumPlanWithoutAnOuterTransaction() {
        Role role = roles.save(Role.builder().name("LEARNER").build());
        PremiumPlan plan = plans.save(PremiumPlan.builder()
                .name("PRO").price(BigDecimal.valueOf(100_000)).durationDays(30).build());
        User user = users.save(User.builder()
                .role(role).premiumPlan(plan).premiumExpiredAt(LocalDateTime.now().plusDays(1))
                .email("jlpt-learner@example.test").loginType("LOCAL").build());
        var principal = new UserPrincipal(user.getId(), user.getEmail(), "",
                List.of(new SimpleGrantedAuthority("ROLE_LEARNER")));
        var practice = mock(JlptService.class);
        var controller = new JlptController(practice, access, null, null, null);

        controller.practiceTypes(principal, "N3");
        controller.practiceQuestions(principal, "N3", "vocabulary", "READ", 20);

        verify(practice).listPracticeTypes("N3", true);
        verify(practice).practiceQuestions("N3", "vocabulary", "READ", 20, true);
    }

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {User.class, Coupon.class})
    @EnableJpaRepositories(basePackageClasses = UserRepository.class)
    @Import(JlptAccessService.class)
    static class JpaConfig {
    }
}

package by.ticketflow.ticket.support;

import by.ticketflow.ticket.admin.domain.GroupMember;
import by.ticketflow.ticket.admin.domain.GroupMemberId;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.admin.infrastructure.CategoryRepository;
import by.ticketflow.ticket.admin.infrastructure.GroupMemberRepository;
import by.ticketflow.ticket.admin.infrastructure.SupportGroupRepository;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.RoleRepository;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfiguration.class)
public abstract class IntegrationTestBase {

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.2");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected RoleRepository roleRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected CategoryRepository categoryRepository;
    @Autowired
    protected SupportGroupRepository groupRepository;
    @Autowired
    protected GroupMemberRepository memberRepository;

    protected static final String PASSWORD = "Demo1234!";

    @BeforeEach
    void resetClock() {
        MutableClock.INSTANCE.reset();
    }

    protected UserAccount createUser(UserRole role) {
        UserAccount user = new UserAccount();
        user.setEmail(role.name().toLowerCase() + "-" + UUID.randomUUID() + "@ticketflow.test");
        user.setFullName("Тестовый " + role.name());
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setRole(roleRepository.findByCode(role).orElseThrow());
        user.setStatus(UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    protected void join(UserAccount user, String groupName) {
        SupportGroup group = groupRepository.findByName(groupName).orElseThrow();
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(group.getId(), user.getId()));
        member.setGroup(group);
        member.setUser(user);
        member.setJoinedAt(Instant.parse("2026-03-01T09:00:00Z"));
        memberRepository.save(member);
    }

    protected Long categoryId(String code) {
        return categoryRepository.findAll().stream()
                .filter(category -> category.getCode().equals(code))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    protected String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}

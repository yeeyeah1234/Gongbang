package com.gongbang.auth.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.auth.domain.VerificationPurpose;
import com.gongbang.auth.dto.LoginRequest;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.notification.service.EmailDispatcher;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "app.profile-storage=local",
            "app.mail-dev-code=false"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
class EmailPrivacyMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired EmailVerificationService verification;
    @Autowired PasswordEncoder encoder;
    @MockBean EmailDispatcher dispatcher;
    final List<String> emails = new ArrayList<>();

    @BeforeEach
    void mailConfigured() {
        when(dispatcher.isMailConfigured()).thenReturn(true);
    }

    String email(boolean registered) {
        String email = UUID.randomUUID() + "@test.local";
        emails.add(email);
        if (registered)
            jdbc.update(
                    "INSERT INTO member(email,nickname,password_hash,login_type,role,status) VALUES (?,?,?,'EMAIL','USER','ACTIVE')",
                    email,
                    "t" + UUID.randomUUID().toString().substring(0, 8),
                    encoder.encode("correctPassword1!"));
        return email;
    }

    @AfterEach
    void cleanup() {
        for (String email : emails) {
            jdbc.update("DELETE FROM email_outbox WHERE to_email=?", email);
            jdbc.update("DELETE FROM email_verification WHERE email=?", email);
            jdbc.update("DELETE FROM member WHERE email=?", email);
        }
    }

    @Test
    void resetUnknownAndKnownHaveSamePublicResponseAndDifferentDeliveryOnly() {
        String known = email(true), unknown = email(false);
        for (String email : List.of(known, unknown)) {
            var response = verification.sendCode(email, VerificationPurpose.RESET, false);
            assertThat(response.devCode()).isNull();
            assertThat(
                            java.time.Duration.between(
                                            response.resendAvailableAt(), response.expiresAt())
                                    .getSeconds())
                    .isEqualTo(150);
        }
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM email_outbox WHERE to_email=?",
                                String.class,
                                known))
                .isEqualTo("PENDING");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM email_outbox WHERE to_email=?",
                                String.class,
                                unknown))
                .isEqualTo("CANCELED");
        verify(dispatcher, never()).dispatch(any());
    }

    String code(String email) {
        String body =
                jdbc.queryForObject(
                        "SELECT body FROM email_outbox WHERE to_email=?", String.class, email);
        var matcher = java.util.regex.Pattern.compile("[0-9]{6}").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group();
    }

    @Test
    void duplicateSignupIsDisclosedAfterProofWithoutRollbackFailure() {
        String known = email(true);
        verification.sendCode(known, VerificationPurpose.SIGNUP, false);
        String code = code(known);
        assertThatThrownBy(() -> verification.verify(known, VerificationPurpose.SIGNUP, code))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_DUPLICATED));
        String unknown = email(false);
        verification.sendCode(unknown, VerificationPurpose.SIGNUP, false);
        String signupCode = code(unknown);
        assertThat(verification.verify(unknown, VerificationPurpose.SIGNUP, signupCode))
                .isNotBlank();
        assertThatThrownBy(
                        () -> verification.verify(unknown, VerificationPurpose.SIGNUP, signupCode))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CODE_EXPIRED));
    }

    @Test
    void concurrentFifthFailureQueuesOneAlertButNeverDisclosesAccountState() throws Exception {
        String known = email(true), unknown = email(false);
        jdbc.update("UPDATE member SET login_fail_count=4 WHERE email=?", known);
        var executor = Executors.newFixedThreadPool(3);
        var start = new CountDownLatch(1);
        try {
            var tasks = new ArrayList<Future<ErrorCode>>();
            for (int i = 0; i < 3; i++)
                tasks.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    return failure(known);
                                }));
            start.countDown();
            for (var task : tasks)
                assertThat(task.get(15, TimeUnit.SECONDS)).isEqualTo(ErrorCode.LOGIN_FAILED);
            assertThat(failure(unknown)).isEqualTo(ErrorCode.LOGIN_FAILED);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT login_fail_count FROM member WHERE email=?",
                                    Integer.class,
                                    known))
                    .isEqualTo(5);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM email_outbox WHERE to_email=? AND mail_type='LOGIN_VERIFICATION_REQUIRED'",
                                    Integer.class,
                                    known))
                    .isEqualTo(1);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    ErrorCode failure(String email) {
        try {
            auth.login(new LoginRequest(email, "wrongPassword", false, null), "privacy-test");
            throw new AssertionError("login succeeded");
        } catch (BusinessException e) {
            assertThat(e.getMessage()).isEqualTo("이메일 또는 비밀번호를 확인해 주세요.");
            return e.getErrorCode();
        }
    }
}

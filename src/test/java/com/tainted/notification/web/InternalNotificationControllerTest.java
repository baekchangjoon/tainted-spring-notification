package com.tainted.notification.web;

import com.tainted.notification.domain.Notification;
import com.tainted.notification.error.GlobalExceptionHandler;
import com.tainted.notification.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * InternalNotificationController + GlobalExceptionHandler 슬라이스 테스트(@WebMvcTest + MockMvc).
 * 정상 조회, 빈 목록, 그리고 서비스 예외가 GlobalExceptionHandler 를 거쳐 500 ProblemDetail 로
 * 변환되는 실제 동작을 검증한다.
 */
@WebMvcTest(InternalNotificationController.class)
@Import(GlobalExceptionHandler.class)
class InternalNotificationControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockBean
    NotificationService notificationService;

    @Test
    void getNotifications_returnsListAsJson() throws Exception {
        when(notificationService.findByUserId("u1")).thenReturn(List.of(
                new Notification("id-1", "u1", "NEW_COMMENT", "{}", "NEW_COMMENT:e1",
                        Instant.parse("2026-06-13T10:00:00Z"))));

        mockMvc.perform(get("/internal/notifications/u1"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$[0].id").value("id-1"))
                .andExpect(jsonPath("$[0].userId").value("u1"))
                .andExpect(jsonPath("$[0].type").value("NEW_COMMENT"))
                .andExpect(jsonPath("$[0].dedupKey").value("NEW_COMMENT:e1"));
    }

    @Test
    void getNotifications_emptyList_returns200EmptyArray() throws Exception {
        when(notificationService.findByUserId("ghost")).thenReturn(List.of());

        mockMvc.perform(get("/internal/notifications/ghost"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void getNotifications_serviceThrows_handledAs500ProblemDetail() throws Exception {
        when(notificationService.findByUserId("boom"))
                .thenThrow(new RuntimeException("redis down"));

        mockMvc.perform(get("/internal/notifications/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Internal server error"))
                .andExpect(jsonPath("$.detail").value("redis down"));
    }
}

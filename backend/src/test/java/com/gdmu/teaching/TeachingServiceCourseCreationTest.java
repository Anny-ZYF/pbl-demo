package com.gdmu.teaching;

import com.gdmu.audit.AuditService;
import com.gdmu.common.BusinessException;
import com.gdmu.security.Role;
import com.gdmu.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;

import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TeachingServiceCourseCreationTest {

    private final TeachingMapper mapper = mock(TeachingMapper.class);
    private final AuditService auditService = mock(AuditService.class);
    private final TeachingService service = new TeachingService(mapper, auditService);
    private final UserPrincipal teacher =
            new UserPrincipal(7L, "teacher01", "侯洁", Role.TEACHER, "hash", true, false, 1);

    private final CourseCreateRequest request =
            new CourseCreateRequest("人工智能应用", "2026-2027第一学期", "2026", null);

    private static String jpegDataUrl() {
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(
                new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x01, 0x02, 0x03});
    }

    @Test
    void generatesEightCharacterCodeOnServerAndReturnsIt() {
        when(mapper.countCourseCode(anyString())).thenReturn(0);
        when(mapper.insertCourse(anyLong(), any(), anyString(), any())).thenReturn(1);
        when(mapper.lastCourseId()).thenReturn(42L);

        Map<String, Object> result = service.createCourse(teacher, request);

        assertEquals(42L, result.get("id"));
        assertEquals("ACTIVE", result.get("status"));
        assertFalse((Boolean) result.get("hasCover"));
        String code = (String) result.get("code");
        assertTrue(code.matches("[A-Z0-9]{8}"), "服务端应生成 8 位（4 字母 + 4 数字）代码：" + code);
        assertEquals(4, code.chars().filter(Character::isLetter).count(), "应含 4 个字母：" + code);
        assertEquals(4, code.chars().filter(Character::isDigit).count(), "应含 4 个数字：" + code);

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> coverCaptor = ArgumentCaptor.forClass(String.class);
        verify(mapper).insertCourse(eq(7L), eq(request), codeCaptor.capture(), coverCaptor.capture());
        assertEquals(code, codeCaptor.getValue());
        assertNull(coverCaptor.getValue());
        verify(auditService).record(any(), eq("COURSE_CREATED"), eq("COURSE"), eq(42L), any());
    }

    @Test
    void retriesWithFreshCodeWhenInsertCollides() {
        when(mapper.countCourseCode(anyString())).thenReturn(0);
        when(mapper.insertCourse(anyLong(), any(), anyString(), any()))
                .thenThrow(new DuplicateKeyException("duplicate code"))
                .thenReturn(1);
        when(mapper.lastCourseId()).thenReturn(43L);

        Map<String, Object> result = service.createCourse(teacher, request);

        assertTrue(((String) result.get("code")).matches("[A-Z0-9]{8}"));
        verify(mapper, times(2)).insertCourse(eq(7L), eq(request), anyString(), any());
    }

    @Test
    void storesValidatedCoverWithTheCourse() {
        String cover = jpegDataUrl();
        CourseCreateRequest withCover =
                new CourseCreateRequest("人工智能应用", "2026-2027第一学期", "2026", cover);
        when(mapper.countCourseCode(anyString())).thenReturn(0);
        when(mapper.insertCourse(anyLong(), any(), anyString(), any())).thenReturn(1);
        when(mapper.lastCourseId()).thenReturn(44L);

        Map<String, Object> result = service.createCourse(teacher, withCover);

        assertTrue((Boolean) result.get("hasCover"));
        ArgumentCaptor<String> coverCaptor = ArgumentCaptor.forClass(String.class);
        verify(mapper).insertCourse(eq(7L), eq(withCover), anyString(), coverCaptor.capture());
        assertEquals(cover, coverCaptor.getValue());
        ArgumentCaptor<Map<String, Object>> detailCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).record(any(), eq("COURSE_CREATED"), eq("COURSE"), eq(44L), detailCaptor.capture());
        assertEquals(true, detailCaptor.getValue().get("hasCover"));
        assertFalse(detailCaptor.getValue().containsKey("coverImage"), "审计不应写入图片内容");
    }

    @Test
    void rejectsUnsupportedCoverBeforeAnyInsert() {
        CourseCreateRequest withSvg = new CourseCreateRequest(
                "人工智能应用", "2026-2027第一学期", "2026", "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=");

        BusinessException exception =
                assertThrows(BusinessException.class, () -> service.createCourse(teacher, withSvg));

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        verify(mapper, never()).insertCourse(anyLong(), any(), anyString(), any());
        verify(auditService, never()).record(any(), anyString(), anyString(), anyLong(), any());
    }

    @Test
    void treatsBlankCoverAsAbsent() {
        CourseCreateRequest blank = new CourseCreateRequest("人工智能应用", "2026-2027第一学期", "2026", "   ");
        when(mapper.countCourseCode(anyString())).thenReturn(0);
        when(mapper.insertCourse(anyLong(), any(), anyString(), any())).thenReturn(1);
        when(mapper.lastCourseId()).thenReturn(45L);

        Map<String, Object> result = service.createCourse(teacher, blank);

        assertFalse((Boolean) result.get("hasCover"));
        ArgumentCaptor<String> coverCaptor = ArgumentCaptor.forClass(String.class);
        verify(mapper).insertCourse(eq(7L), eq(blank), anyString(), coverCaptor.capture());
        assertNull(coverCaptor.getValue());
    }
}

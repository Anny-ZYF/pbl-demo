package com.gdmu.teaching;

import com.gdmu.audit.AuditService;
import com.gdmu.common.BusinessException;
import com.gdmu.security.Role;
import com.gdmu.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TeachingServiceCourseDeletionTest {

    private final TeachingMapper mapper = mock(TeachingMapper.class);
    private final AuditService auditService = mock(AuditService.class);
    private final TeachingService service = new TeachingService(mapper, auditService);
    private final UserPrincipal teacher =
            new UserPrincipal(7L, "teacher01", "侯洁", Role.TEACHER, "hash", true, false, 1);

    @Test
    void archivesOwnCourseAndWritesAudit() {
        when(mapper.ownsCourse(42L, 7L)).thenReturn(1);
        when(mapper.courseForArchive(42L, 7L)).thenReturn(
                Map.of("id", 42L, "code", "AB12CD34", "name", "操作系统", "status", "ACTIVE"));
        when(mapper.archiveCourse(42L, 7L)).thenReturn(1);

        Map<String, Object> result = service.deleteCourse(teacher, 42L);

        assertEquals(42L, result.get("id"));
        assertEquals("ARCHIVED", result.get("status"));
        assertEquals("ARCHIVE", result.get("mode"));
        verify(mapper).archiveCourse(42L, 7L);
        verify(auditService).record(any(), eq("COURSE_ARCHIVED"), eq("COURSE"), eq(42L), any());
    }

    @Test
    void rejectsCourseOwnedByAnotherTeacher() {
        when(mapper.ownsCourse(99L, 7L)).thenReturn(0);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.deleteCourse(teacher, 99L));

        assertEquals(HttpStatus.NOT_FOUND, error.status());
        verify(mapper, never()).archiveCourse(anyLong(), anyLong());
        verifyNoInteractions(auditService);
    }

    @Test
    void rejectsRepeatedDeletion() {
        when(mapper.ownsCourse(42L, 7L)).thenReturn(1);
        when(mapper.courseForArchive(42L, 7L)).thenReturn(Map.of("id", 42L, "status", "ARCHIVED"));
        when(mapper.archiveCourse(42L, 7L)).thenReturn(0);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.deleteCourse(teacher, 42L));

        assertEquals(HttpStatus.CONFLICT, error.status());
        verifyNoInteractions(auditService);
    }
}

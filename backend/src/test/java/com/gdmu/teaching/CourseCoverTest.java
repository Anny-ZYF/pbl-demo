package com.gdmu.teaching;

import com.gdmu.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CourseCoverTest {

    private static String dataUrl(String mime, byte[] bytes) {
        return "data:image/" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x10, 0x20};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0x01};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P'};

    @Test
    void treatsMissingCoverAsNull() {
        assertNull(CourseCover.requireValid(null));
        assertNull(CourseCover.requireValid(""));
        assertNull(CourseCover.requireValid("   "));
    }

    @Test
    void acceptsSupportedImagesWithMatchingMagicNumbers() {
        assertEquals(dataUrl("jpeg", JPEG), CourseCover.requireValid(dataUrl("jpeg", JPEG)));
        assertEquals(dataUrl("png", PNG), CourseCover.requireValid(dataUrl("png", PNG)));
        assertEquals(dataUrl("webp", WEBP), CourseCover.requireValid(dataUrl("webp", WEBP)));
    }

    @Test
    void rejectsUnsupportedOrMalformedPrefix() {
        assertBadRequest("data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=");
        assertBadRequest("/api/v1/files?key=2026/12/teacher/1/cover.png");
        assertBadRequest("data:IMAGE/JPEG;base64," + Base64.getEncoder().encodeToString(JPEG));
        assertBadRequest("data:image/gif;base64," + Base64.getEncoder().encodeToString(JPEG));
        assertBadRequest("data:image/jpeg;base64,");
    }

    @Test
    void rejectsPayloadThatIsNotTheDeclaredImageType() {
        assertBadRequest("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(PNG));
        assertBadRequest("data:image/png;base64," + Base64.getEncoder().encodeToString(WEBP));
        assertBadRequest("data:image/webp;base64," + Base64.getEncoder().encodeToString(JPEG));
    }

    @Test
    void rejectsInvalidBase64AndSurroundingWhitespace() {
        assertBadRequest("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(JPEG) + "!");
        assertBadRequest("data:image/jpeg;base64,%%%%");
        assertBadRequest(" " + dataUrl("jpeg", JPEG));
        assertBadRequest(dataUrl("jpeg", JPEG) + "\n");
    }

    @Test
    void rejectsOversizedPayload() {
        String huge = "A".repeat(CourseCover.MAX_LENGTH);
        assertBadRequest("data:image/jpeg;base64," + huge);
    }

    private static void assertBadRequest(String value) {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> CourseCover.requireValid(value), value.substring(0, Math.min(40, value.length())));
        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
    }
}

package com.gdmu.teaching;

import com.gdmu.common.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.Base64;

/**
 * 课程封面是教师新建课程时可选上传的图片，以压缩后的 data URL 保存在 course 行内。
 *
 * 只接受 jpeg / png / webp，并同时校验长度、base64 字符、解码结果与文件魔数：
 * 这样数据库里不会混入任意文本，前端 {@code <img>} 也不会渲染出非图片内容。
 * 上限与 frontend/src/utils/courseCover.js 保持一致。
 */
public final class CourseCover {
    /** data URL 字符数上限。 */
    public static final int MAX_LENGTH = 400_000;
    /** 解码后的图片字节上限。 */
    public static final int MAX_BYTES = 300 * 1024;

    private static final String JPEG = "data:image/jpeg;base64,";
    private static final String PNG = "data:image/png;base64,";
    private static final String WEBP = "data:image/webp;base64,";

    private CourseCover() {
    }

    /** 未设置（null / 空白）返回 null；合法时原样返回，非法时抛 400。 */
    public static String requireValid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!value.equals(value.strip())) {
            throw invalid("课程封面格式不正确");
        }
        if (value.length() > MAX_LENGTH) {
            throw invalid("课程封面图片过大，请更换图片后重试");
        }
        String prefix = prefixOf(value);
        if (prefix == null) {
            throw invalid("课程封面仅支持 JPG、PNG、WebP 图片");
        }
        String payload = value.substring(prefix.length());
        if (payload.isEmpty() || !isBase64(payload)) {
            throw invalid("课程封面内容不是有效的图片数据");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException exception) {
            throw invalid("课程封面内容不是有效的图片数据");
        }
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw invalid("课程封面图片大小超出限制，请更换图片后重试");
        }
        if (!hasExpectedMagic(bytes, prefix)) {
            throw invalid("课程封面内容与图片类型不匹配");
        }
        return value;
    }

    private static String prefixOf(String value) {
        if (value.startsWith(JPEG)) return JPEG;
        if (value.startsWith(PNG)) return PNG;
        if (value.startsWith(WEBP)) return WEBP;
        return null;
    }

    private static boolean isBase64(String payload) {
        int padding = 0;
        for (int index = 0; index < payload.length(); index += 1) {
            char ch = payload.charAt(index);
            if (ch == '=') {
                padding += 1;
                if (padding > 2 || index < payload.length() - 2) return false;
                continue;
            }
            if (padding > 0) return false;
            boolean valid = (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9') || ch == '+' || ch == '/';
            if (!valid) return false;
        }
        return true;
    }

    private static boolean hasExpectedMagic(byte[] bytes, String prefix) {
        if (prefix.equals(JPEG)) {
            return bytes.length >= 3
                    && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
        }
        if (prefix.equals(PNG)) {
            return bytes.length >= 8
                    && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && (bytes[4] & 0xff) == 0x0d && (bytes[5] & 0xff) == 0x0a
                    && (bytes[6] & 0xff) == 0x1a && (bytes[7] & 0xff) == 0x0a;
        }
        return bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, message);
    }
}

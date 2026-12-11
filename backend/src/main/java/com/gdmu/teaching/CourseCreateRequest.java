package com.gdmu.teaching;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 教师新建课程：课程代码由服务端生成，起止日期不再由教师端录入。
 * coverImage 可选，为前端压缩后的 jpeg/png/webp data URL，实际校验见 CourseCover。
 */
public record CourseCreateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 32) String term,
        @Size(max = 4) String grade,
        @Size(max = CourseCover.MAX_LENGTH) String coverImage) {
}

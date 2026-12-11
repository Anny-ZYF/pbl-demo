-- Optional course cover image. A teacher may attach one picture when creating a
-- course; the card header shows that picture, and courses without a cover fall
-- back to showing the course name instead of the old static "PBL" artwork.
--
-- The image is stored as a length-limited data URL on the course row itself.
-- It deliberately does NOT go through /api/v1/files: that endpoint requires a
-- JWT and returns Content-Disposition: attachment, so a plain <img> could never
-- render it, and a separate file volume would be needed after every deployment.
-- A cover is course metadata, so it travels with the row and its snapshots.
--
-- The service accepts only jpeg/png/webp data URLs with a verified magic number
-- and a hard size limit (see com.gdmu.teaching.CourseCover). Existing courses
-- are left NULL on purpose; nothing is invented for historic rows.
--
-- Version note: V10's comment says future SCORING migrations start at 11. This
-- migration takes version 11, so the next scoring migration must start at 12.
-- Never edit the already-applied V10 file: changing its text changes its Flyway
-- checksum and prevents the application from starting.

ALTER TABLE course
    ADD COLUMN cover_image MEDIUMTEXT NULL
        COMMENT '可选课程封面：压缩后的 data URL（jpeg/png/webp），为空时前端显示课程名'
        AFTER grade;

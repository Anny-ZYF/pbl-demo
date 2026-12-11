-- V5 为「生物医学工程学院」的 5 个专业各预置了 1~30 号班级，只是旧版「班级号下拉」的占位数据。
-- V6 改为「班级按学院统一编号、按需自动创建」后，这些占位班不再需要，但在全新部署的库里会全部保留下来，
-- 管理员「组织与账号」的组织树里就会出现 30 个 0 人的空班级。
--
-- 这里只删除同时满足以下条件的班级，任何有真实引用的班级都不会被删除：
--   1. 班名等于 1~30 的十进制字符串（与 V5 生成方式一致，排除 '24级莞信管03班' 等真实班名）；
--   2. 没有任何学生账号（student_users.class_id）引用；
--   3. 没有任何小组（group_table.class_id）引用。
-- 若某个班号之后又需要，导入学生时会按 (学院, 班号) 自动重建，不会丢失业务数据。
DELETE target
FROM `class` target
JOIN (
    SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
    UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9 UNION ALL SELECT 10
    UNION ALL SELECT 11 UNION ALL SELECT 12 UNION ALL SELECT 13 UNION ALL SELECT 14 UNION ALL SELECT 15
    UNION ALL SELECT 16 UNION ALL SELECT 17 UNION ALL SELECT 18 UNION ALL SELECT 19 UNION ALL SELECT 20
    UNION ALL SELECT 21 UNION ALL SELECT 22 UNION ALL SELECT 23 UNION ALL SELECT 24 UNION ALL SELECT 25
    UNION ALL SELECT 26 UNION ALL SELECT 27 UNION ALL SELECT 28 UNION ALL SELECT 29 UNION ALL SELECT 30
) numbers ON target.name = CAST(numbers.n AS CHAR)
WHERE NOT EXISTS (SELECT 1 FROM student_users s WHERE s.class_id = target.id)
  AND NOT EXISTS (SELECT 1 FROM group_table g WHERE g.class_id = target.id);

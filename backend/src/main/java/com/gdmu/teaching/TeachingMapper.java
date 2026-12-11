package com.gdmu.teaching;

import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Mapper
public interface TeachingMapper {
    @Insert("""
            INSERT INTO course(code,name,teacher_id,term,grade,cover_image,status,create_time,update_time)
            VALUES(#{code},#{r.name},#{teacherId},#{r.term},#{r.grade},#{coverImage},
                   'ACTIVE',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            """)
    int insertCourse(@Param("teacherId") long teacherId, @Param("r") CourseCreateRequest request,
                     @Param("code") String code, @Param("coverImage") String coverImage);

    @Select("SELECT COUNT(*) FROM course WHERE code=#{code}")
    int countCourseCode(@Param("code") String code);

    @Select("SELECT LAST_INSERT_ID()")
    long lastCourseId();

    @Select("""
            SELECT c.id,c.code,c.name,c.term,c.grade,c.status,c.cover_image AS coverImage,
                   c.begin_date AS beginDate,c.end_date AS endDate,
                   (SELECT COUNT(*) FROM student_course sc WHERE sc.course_id=c.id AND sc.status='ACTIVE') AS studentCount
            FROM course c WHERE c.teacher_id=#{teacherId} AND c.status<>'ARCHIVED' ORDER BY c.id DESC
            """)
    List<Map<String, Object>> teacherCourses(long teacherId);

    @Select("SELECT COUNT(*) FROM course WHERE id=#{courseId} AND teacher_id=#{teacherId}")
    int ownsCourse(@Param("courseId") long courseId, @Param("teacherId") long teacherId);

    /** 删除课程使用归档：保留作业、团队、提交、成绩与审计历史，只把课程移出教师/学生列表。 */
    @Select("SELECT id,code,name,status FROM course WHERE id=#{courseId} AND teacher_id=#{teacherId}")
    Map<String, Object> courseForArchive(@Param("courseId") long courseId, @Param("teacherId") long teacherId);

    @Update("""
            UPDATE course SET status='ARCHIVED',update_time=CURRENT_TIMESTAMP(3)
            WHERE id=#{courseId} AND teacher_id=#{teacherId} AND status<>'ARCHIVED'
            """)
    int archiveCourse(@Param("courseId") long courseId, @Param("teacherId") long teacherId);

    @Select("""
            SELECT a.id,a.title,a.description,a.deadline,a.status,a.published_at AS publishedAt,a.total_score AS totalScore,
                   a.standard_group_size AS standardGroupSize,a.created_at AS createdAt,
                   (SELECT COUNT(*) FROM group_table g WHERE g.assignment_id=a.id
                      AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')) AS groupCount,
                   (SELECT COUNT(*) FROM submission s JOIN group_table g ON g.id=s.group_id
                      WHERE s.assignment_id=a.id AND g.assignment_id=a.id AND s.status <> 'DRAFT') AS submissionCount,
                   (SELECT COUNT(DISTINCT s.group_id) FROM submission s JOIN group_table g ON g.id=s.group_id
                      WHERE s.assignment_id=a.id AND g.assignment_id=a.id
                        AND s.is_latest=1 AND s.status <> 'DRAFT') AS submittedGroupCount,
                   (SELECT COUNT(DISTINCT s.group_id) FROM submission s JOIN group_table g ON g.id=s.group_id
                      WHERE s.assignment_id=a.id AND g.assignment_id=a.id
                        AND s.is_latest=1 AND s.status <> 'DRAFT' AND s.teacher_score IS NULL) AS pendingReviewCount
            FROM assignment a WHERE a.course_id=#{courseId} AND a.teacher_id=#{teacherId}
              AND a.status<>'ARCHIVED'
            ORDER BY a.created_at DESC
            """)
    List<Map<String, Object>> teacherAssignments(@Param("courseId") long courseId, @Param("teacherId") long teacherId);

    @Select("""
            <script>
            SELECT s.id AS studentId,s.student_user_id AS studentNo,s.name,
                   c.name AS className,m.name AS majorName,
                   <choose>
                     <when test='assignmentId != null'>
                       EXISTS(SELECT 1 FROM group_member gm JOIN group_table g ON g.id=gm.group_id
                         WHERE gm.student_id=s.id AND gm.status='ACTIVE'
                           AND g.assignment_id=#{assignmentId} AND g.team_status NOT IN ('DISSOLVED','ARCHIVED'))
                     </when>
                     <otherwise>FALSE</otherwise>
                   </choose> AS assignedToGroup
            FROM student_course sc
            JOIN student_users s ON s.id=sc.student_id
            LEFT JOIN `class` c ON c.id=s.class_id
            LEFT JOIN major m ON m.id=s.major_id
            WHERE sc.course_id=#{courseId} AND sc.status='ACTIVE' AND s.status=1
            ORDER BY s.student_user_id
            </script>
            """)
    List<Map<String, Object>> courseStudents(@Param("courseId") long courseId,
                                             @Param("assignmentId") Long assignmentId);

    @Select("""
            SELECT s.id AS studentId,s.student_user_id AS studentNo,s.name,
                   m.name AS majorName,c.name AS className,
                   CASE WHEN g.id IS NULL THEN NULL ELSE CONCAT('Team', LPAD(COALESCE(CAST(REGEXP_SUBSTR(g.name, '[0-9]+') AS UNSIGNED), g.id), 2, '0')) END AS groupName,
                   -- 组长信息只用于成绩查看页的组头展示，不影响任何成绩计算。
                   CASE WHEN gm.role='LEADER' THEN 1 ELSE 0 END AS isLeader,
                   sr.id AS scoringRunId,sr.status AS runStatus,COALESCE(rev.revised_score, r.final_score, fs.score) AS finalScore,
                   r.rule_score AS ruleScore,r.model_score AS modelScore,r.final_score AS suggestedScore,
                   r.status AS scoringStatus,
                   CASE WHEN sr.id IS NOT NULL THEN sr.status='PUBLISHED' AND r.status='PUBLISHED'
                        ELSE COALESCE(i.is_published, 0) END AS scorePublished,
                   COALESCE(r.contribution, i.contribution_ratio / 100,
                     (SELECT SUM(wi.share * ap.weight) FROM workload_item wi
                      JOIN workload_set ws ON ws.id=wi.workload_set_id
                      JOIN assignment_parts ap ON ap.id=wi.assignment_part_id
                      WHERE ws.assignment_id=#{assignmentId} AND ws.group_id=g.id
                        AND ws.status='LOCKED' AND wi.student_id=s.id),
                     -- 没有分工版本时不能立刻显示均分：截止前学生还有机会填，贡献度是未知的（NULL -> 前端显示 —）；
                     -- 只有过了截止仍为空，评分才会走 equal_split，这里才按 1/人数 展示。
                     (SELECT CASE WHEN a.deadline IS NULL OR a.deadline <= CURRENT_TIMESTAMP
                                  THEN 1.0 / NULLIF((SELECT COUNT(*) FROM group_member gm2
                                                     WHERE gm2.group_id=g.id AND gm2.status='ACTIVE'), 0)
                             END
                      FROM assignment a WHERE a.id=#{assignmentId})) AS contributionRatio,
                   COALESCE(r.group_score, i.teacher_score,
                     (SELECT sub.teacher_score FROM submission sub
                      WHERE sub.assignment_id=#{assignmentId} AND sub.group_id=g.id
                        AND sub.is_latest=1 ORDER BY sub.id DESC LIMIT 1)) AS groupScore,
                   COALESCE(rev.revised_score, r.final_score, i.individual_final_score) AS individualFinalScore
            FROM student_course sc JOIN student_users s ON s.id=sc.student_id
            LEFT JOIN major m ON m.id=s.major_id
            LEFT JOIN `class` c ON c.id=s.class_id
            LEFT JOIN group_member gm ON gm.student_id=s.id AND gm.status='ACTIVE'
              AND gm.group_id IN (SELECT id FROM group_table WHERE assignment_id=#{assignmentId})
            LEFT JOIN group_table g ON g.id=gm.group_id AND g.assignment_id=#{assignmentId}
            LEFT JOIN final_score fs ON fs.student_id=s.id AND fs.assignment_id=#{assignmentId}
            LEFT JOIN scoring_run sr ON sr.id=(
              SELECT sr2.id FROM scoring_run sr2
              JOIN score_result r2 ON r2.scoring_run_id=sr2.id AND r2.student_id=s.id
              WHERE sr2.assignment_id=#{assignmentId}
              ORDER BY sr2.id DESC LIMIT 1)
            LEFT JOIN score_result r ON r.student_id=s.id AND r.scoring_run_id=sr.id
            LEFT JOIN score_revision rev ON rev.id=(
              SELECT revision.id FROM score_revision revision WHERE revision.score_result_id=r.id
              ORDER BY revision.created_at DESC, revision.id DESC LIMIT 1)
            LEFT JOIN individual_score i ON i.student_id=s.id AND i.submission_id=(
              SELECT sub.id FROM submission sub WHERE sub.assignment_id=#{assignmentId}
                AND sub.group_id=g.id AND sub.is_latest=1 ORDER BY sub.id DESC LIMIT 1)
            WHERE sc.course_id=#{courseId} AND sc.status='ACTIVE' AND s.status=1
            ORDER BY s.student_user_id
            """)
    List<Map<String, Object>> teacherScores(@Param("courseId") long courseId,
                                            @Param("assignmentId") long assignmentId);

    /**
     * 系统班级库列表（V6 起班级按院系唯一）。enrolledCount 只统计当前课程中
     * 仍然 ACTIVE 且账号有效的学生，因此 studentCount - enrolledCount 就是
     * 本次可导入人数；DROPPED 的学生重新导入会被恢复。
     */
    @Select("""
            <script>
            SELECT c.id,c.name,c.grade,c.department_id AS departmentId,d.name AS departmentName,
                   (SELECT COUNT(*) FROM student_users s WHERE s.class_id=c.id AND s.status=1) AS studentCount,
                   (SELECT COUNT(*) FROM student_course sc JOIN student_users s ON s.id=sc.student_id
                      WHERE sc.course_id=#{courseId} AND sc.status='ACTIVE'
                        AND s.status=1 AND s.class_id=c.id) AS enrolledCount
            FROM `class` c LEFT JOIN department d ON d.id=c.department_id
            WHERE c.status='ACTIVE'
            <if test='keyword != null and keyword != ""'>
              AND (c.name LIKE CONCAT('%',#{keyword},'%') OR d.name LIKE CONCAT('%',#{keyword},'%')
                   OR c.grade LIKE CONCAT('%',#{keyword},'%'))
            </if>
            ORDER BY d.name,c.grade,c.name,c.id
            </script>
            """)
    List<Map<String, Object>> importableClasses(@Param("courseId") long courseId,
                                                @Param("keyword") String keyword);

    @Select("SELECT COUNT(*) FROM `class` WHERE id=#{classId} AND status='ACTIVE'")
    int activeClass(long classId);

    @Select("""
            SELECT s.id AS studentId,s.student_user_id AS studentNo,s.name,m.name AS majorName,
                   CASE WHEN sc.status='ACTIVE' THEN TRUE ELSE FALSE END AS enrolled
            FROM student_users s
            LEFT JOIN major m ON m.id=s.major_id
            LEFT JOIN student_course sc ON sc.student_id=s.id AND sc.course_id=#{courseId}
            WHERE s.class_id=#{classId} AND s.status=1
            ORDER BY s.student_user_id
            """)
    List<Map<String, Object>> classRoster(@Param("classId") long classId,
                                          @Param("courseId") long courseId);

    @Select("SELECT s.id FROM student_users s WHERE s.class_id=#{classId} AND s.status=1 ORDER BY s.id")
    List<Long> activeStudentIdsByClass(long classId);

    @Select("SELECT id FROM student_users WHERE student_user_id=#{studentNo} AND status=1")
    Long studentIdByNo(String studentNo);

    @Insert("""
            INSERT INTO student_course(student_id,course_id,status,join_method,join_time,create_time,update_time)
            VALUES(#{studentId},#{courseId},'ACTIVE','IMPORT',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE status='ACTIVE',join_method='IMPORT',join_time=CURRENT_TIMESTAMP,update_time=CURRENT_TIMESTAMP
            """)
    int importStudent(@Param("studentId") long studentId, @Param("courseId") long courseId);

    @Select("SELECT status FROM student_course WHERE student_id=#{studentId} AND course_id=#{courseId}")
    String studentCourseStatus(@Param("studentId") long studentId, @Param("courseId") long courseId);

    @Update("UPDATE student_course SET status='DROPPED',update_time=CURRENT_TIMESTAMP WHERE student_id=#{studentId} AND course_id=#{courseId} AND status='ACTIVE'")
    int dropStudent(@Param("studentId") long studentId, @Param("courseId") long courseId);

    /** 批量移除：只处理仍为 ACTIVE 的记录，返回实际改动行数。 */
    @Update("""
            <script>
            UPDATE student_course SET status='DROPPED',update_time=CURRENT_TIMESTAMP
            WHERE course_id=#{courseId} AND status='ACTIVE' AND student_id IN
            <foreach collection='studentIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    int dropStudents(@Param("courseId") long courseId, @Param("studentIds") List<Long> studentIds);

    @Insert("""
            INSERT INTO assignment(title,description,course_id,teacher_id,deadline,status,published_at,total_score,
              require_contribution,enable_intelligent_scoring,standard_group_size,created_at,updated_at)
            VALUES(#{r.title},#{r.description},#{courseId},#{teacherId},#{r.deadline},'PUBLISHED',CURRENT_TIMESTAMP,#{r.totalScore},
              1,1,#{r.standardGroupSize},CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            """)
    int insertAssignment(@Param("courseId") long courseId, @Param("teacherId") long teacherId,
                         @Param("r") AssignmentCreateRequest request);

    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    @Insert("""
            INSERT INTO assignment_parts(assignment_id,part_name,part_description,weight,sort_order,create_time,update_time)
            VALUES(#{assignmentId},#{name},#{description},#{weight},#{sortOrder},CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            """)
    int insertAssignmentPart(@Param("assignmentId") long assignmentId, @Param("name") String name,
                             @Param("description") String description, @Param("weight") double weight,
                             @Param("sortOrder") int sortOrder);

    @Select("""
            SELECT a.id,a.title,a.description,a.deadline,a.status,a.published_at AS publishedAt,
                   a.total_score AS totalScore,a.standard_group_size AS standardGroupSize,
                   a.course_id AS courseId,
                   (SELECT COUNT(*) FROM group_table g WHERE g.assignment_id=a.id
                      AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')) AS groupCount,
                   (SELECT COUNT(*) FROM submission s JOIN group_table g ON g.id=s.group_id
                      WHERE s.assignment_id=a.id AND g.assignment_id=a.id AND s.status <> 'DRAFT') AS submissionCount
            FROM assignment a WHERE a.id=#{assignmentId} AND a.teacher_id=#{teacherId}
            """)
    Map<String, Object> teacherAssignmentDetail(@Param("assignmentId") long assignmentId,
                                                @Param("teacherId") long teacherId);

    @Select("""
            SELECT id,part_name AS name,part_description AS description,weight,sort_order AS sortOrder
            FROM assignment_parts WHERE assignment_id=#{assignmentId} ORDER BY sort_order,id
            """)
    List<Map<String, Object>> assignmentParts(long assignmentId);

    @Select("""
            SELECT (SELECT COUNT(*) FROM group_table WHERE assignment_id=#{assignmentId})
                 + (SELECT COUNT(*) FROM workload_set WHERE assignment_id=#{assignmentId})
                 + (SELECT COUNT(*) FROM submission WHERE assignment_id=#{assignmentId})
                 + (SELECT COUNT(*) FROM scoring_run WHERE assignment_id=#{assignmentId})
            """)
    int assignmentDependencyCount(long assignmentId);

    @Select("""
            SELECT (SELECT COUNT(*) FROM submission WHERE assignment_id=#{assignmentId} AND is_score_published=1)
                 + (SELECT COUNT(*) FROM score_result r JOIN scoring_run sr ON sr.id=r.scoring_run_id
                    WHERE sr.assignment_id=#{assignmentId} AND r.status='PUBLISHED')
            """)
    int assignmentPublishedScoreCount(long assignmentId);

    // 学生是否保存过分工。此时只能改分支元信息，不能增删评分项（workload_item 通过 part id 关联）。
    @Select("SELECT COUNT(*) FROM workload_set WHERE assignment_id=#{assignmentId}")
    int assignmentWorkloadCount(long assignmentId);

    // 是否已产生评分（模型评分运行/评分结果/教师手评）。此时评价分支全部锁定。
    @Select("""
            SELECT (SELECT COUNT(*) FROM scoring_run WHERE assignment_id=#{assignmentId})
                 + (SELECT COUNT(*) FROM score_result r JOIN scoring_run sr ON sr.id=r.scoring_run_id
                    WHERE sr.assignment_id=#{assignmentId})
                 + (SELECT COUNT(*) FROM submission WHERE assignment_id=#{assignmentId}
                    AND teacher_score IS NOT NULL)
            """)
    int assignmentScoredCount(long assignmentId);

    @Update("""
            UPDATE assignment_parts SET part_name=#{name},part_description=#{description},
              weight=#{weight},sort_order=#{sortOrder},update_time=CURRENT_TIMESTAMP
            WHERE id=#{partId} AND assignment_id=#{assignmentId}
            """)
    int updateAssignmentPart(@Param("assignmentId") long assignmentId, @Param("partId") long partId,
                             @Param("name") String name, @Param("description") String description,
                             @Param("weight") double weight, @Param("sortOrder") int sortOrder);

    @Select("SELECT deadline FROM assignment WHERE id=#{assignmentId} AND teacher_id=#{teacherId}")
    LocalDateTime assignmentDeadlineForTeacher(@Param("assignmentId") long assignmentId,
                                               @Param("teacherId") long teacherId);

    @Update("""
            UPDATE assignment SET title=#{r.title},description=#{r.description},deadline=#{r.deadline},
              standard_group_size=#{r.standardGroupSize},total_score=#{r.totalScore},
              updated_at=CURRENT_TIMESTAMP
            WHERE id=#{assignmentId} AND teacher_id=#{teacherId} AND status<>'ARCHIVED'
            """)
    int updateAssignment(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId,
                         @Param("r") AssignmentUpdateRequest request);

    @Delete("DELETE FROM assignment_parts WHERE assignment_id=#{assignmentId}")
    int deleteAssignmentParts(long assignmentId);

    @Update("""
            UPDATE assignment SET status='ARCHIVED',updated_at=CURRENT_TIMESTAMP
            WHERE id=#{assignmentId} AND teacher_id=#{teacherId} AND status<>'ARCHIVED'
            """)
    int archiveAssignment(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Update("""
            UPDATE assignment SET status='PUBLISHED',updated_at=CURRENT_TIMESTAMP
            WHERE id=#{assignmentId} AND teacher_id=#{teacherId} AND status='DRAFT'
            """)
    int publishAssignment(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("""
            SELECT g.id,g.name,g.status,g.team_status AS teamStatus,g.max_members AS maxMembers,
                   s.name AS leaderName,
                   (SELECT COUNT(*) FROM group_member gm WHERE gm.group_id=g.id AND gm.status='ACTIVE') AS memberCount
            FROM group_table g LEFT JOIN student_users s ON s.id=g.leader_student_id
            JOIN assignment a ON a.id=g.assignment_id
            WHERE g.assignment_id=#{assignmentId} AND a.teacher_id=#{teacherId} ORDER BY g.id
            """)
    List<Map<String, Object>> groups(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("""
            SELECT COUNT(*) FROM group_table g JOIN assignment a ON a.id=g.assignment_id
            WHERE g.id=#{groupId} AND g.assignment_id=#{assignmentId} AND a.teacher_id=#{teacherId}
              AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')
            """)
    int ownsGroup(@Param("groupId") long groupId, @Param("assignmentId") long assignmentId,
                  @Param("teacherId") long teacherId);

    @Select("""
            SELECT s.id AS studentId,s.student_user_id AS studentNo,s.name,gm.role,gm.status,
                   c.name AS className,gm.joined_at AS joinedAt
            FROM group_member gm JOIN student_users s ON s.id=gm.student_id
            LEFT JOIN `class` c ON c.id=s.class_id
            WHERE gm.group_id=#{groupId} ORDER BY CASE gm.role WHEN 'LEADER' THEN 0 ELSE 1 END,s.student_user_id
            """)
    List<Map<String, Object>> groupMembers(long groupId);

    @Select("""
            SELECT s.id AS studentId,s.student_user_id AS studentNo,s.name,gm.role,gm.status,
                   c.name AS className,gm.joined_at AS joinedAt,
                   COALESCE((SELECT i.contribution_ratio FROM individual_score i
                             JOIN submission sub ON sub.id=i.submission_id
                             WHERE i.student_id=s.id AND sub.assignment_id=#{assignmentId}
                               AND sub.group_id=gm.group_id AND sub.is_latest=1
                             ORDER BY i.id DESC LIMIT 1),
                            (SELECT SUM(wi.share * ap.weight) * 100 FROM workload_item wi
                             JOIN workload_set ws ON ws.id=wi.workload_set_id
                             JOIN assignment_parts ap ON ap.id=wi.assignment_part_id
                             WHERE ws.assignment_id=#{assignmentId} AND ws.group_id=gm.group_id
                               AND ws.status='LOCKED' AND wi.student_id=s.id)) AS contributionRatio
            FROM group_member gm JOIN student_users s ON s.id=gm.student_id
            LEFT JOIN `class` c ON c.id=s.class_id
            WHERE gm.group_id=#{groupId} AND gm.status='ACTIVE'
            ORDER BY CASE gm.role WHEN 'LEADER' THEN 0 ELSE 1 END,s.student_user_id
            """)
    List<Map<String, Object>> studentGroupMembers(@Param("groupId") long groupId,
                                                  @Param("assignmentId") long assignmentId);

    @Select("SELECT COUNT(*) FROM assignment WHERE id=#{assignmentId} AND teacher_id=#{teacherId}")
    int ownsAssignment(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("SELECT course_id FROM assignment WHERE id=#{assignmentId} AND teacher_id=#{teacherId}")
    Long assignmentCourse(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("SELECT standard_group_size FROM assignment WHERE id=#{assignmentId} AND teacher_id=#{teacherId}")
    Integer assignmentStandardGroupSize(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("""
            <script>
            SELECT COUNT(DISTINCT sc.student_id) FROM student_course sc
            WHERE sc.course_id=#{courseId} AND sc.status='ACTIVE' AND sc.student_id IN
            <foreach collection='studentIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    int eligibleStudentCount(@Param("courseId") long courseId, @Param("studentIds") List<Long> studentIds);

    @Select("""
            <script>
            SELECT COUNT(*) FROM group_member gm JOIN group_table g ON g.id=gm.group_id
            WHERE g.assignment_id=#{assignmentId} AND gm.status='ACTIVE' AND gm.student_id IN
            <foreach collection='studentIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    int existingAssignmentMemberships(@Param("assignmentId") long assignmentId,
                                      @Param("studentIds") List<Long> studentIds);

    @Insert("""
            INSERT INTO group_table(name,course_id,assignment_id,leader_student_id,status,team_status,max_members,
              description,create_time,update_time)
            VALUES(#{r.name},#{courseId},#{assignmentId},#{r.leaderStudentId},1,'CONFIRMED',#{memberCount},
              #{r.description},CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            """)
    int insertGroup(@Param("assignmentId") long assignmentId, @Param("courseId") long courseId,
                    @Param("memberCount") int memberCount, @Param("r") GroupCreateRequest request);

    @Insert("""
            INSERT INTO group_member(group_id,assignment_id,student_id,role,status,joined_at)
            VALUES(#{groupId},#{assignmentId},#{studentId},#{role},'ACTIVE',CURRENT_TIMESTAMP)
            """)
    int insertGroupMember(@Param("groupId") long groupId, @Param("assignmentId") long assignmentId,
                          @Param("studentId") long studentId, @Param("role") String role);

    @Select("""
            SELECT s.id,s.assignment_id AS assignmentId,s.group_id AS groupId,g.name AS groupName,
                   s.attempt_no AS attemptNo,s.is_latest AS latest,
                   s.content,s.file_path AS filePath,s.submit_note AS note,
                   s.submit_time AS submitTime,s.status,s.teacher_score AS teacherScore,
                   s.teacher_comment AS teacherComment,s.is_score_published AS scorePublished,
                   COALESCE(leader.name,
                     (SELECT member.name FROM group_member gm
                      JOIN student_users member ON member.id=gm.student_id
                      WHERE gm.group_id=g.id AND gm.status='ACTIVE' AND gm.role='LEADER'
                      ORDER BY gm.id LIMIT 1)) AS leaderName,
                   (SELECT JSON_ARRAYAGG(JSON_OBJECT('id',sa.id,'storageKey',sa.storage_key,
                           'originalName',sa.original_name,'fileSize',sa.file_size))
                    FROM submission_attachment sa WHERE sa.submission_id=s.id) AS attachments
            FROM submission s JOIN assignment a ON a.id=s.assignment_id
            JOIN group_table g ON g.id=s.group_id AND g.assignment_id=a.id
            LEFT JOIN student_users leader ON leader.id=g.leader_student_id
            WHERE a.teacher_id=#{teacherId} AND a.id=#{assignmentId} AND s.is_latest=1
              AND s.status <> 'DRAFT'
            ORDER BY s.submit_time DESC
            """)
    List<Map<String, Object>> submissions(@Param("assignmentId") long assignmentId, @Param("teacherId") long teacherId);

    @Select("""
            SELECT sa.id,sa.storage_key AS storageKey,sa.original_name AS originalName,sa.file_size AS fileSize
            FROM submission_attachment sa
            JOIN submission s ON s.id=sa.submission_id
            JOIN assignment a ON a.id=s.assignment_id
            WHERE sa.submission_id=#{submissionId} AND a.teacher_id=#{teacherId}
              AND s.status <> 'DRAFT'
            ORDER BY sa.id
            """)
    List<Map<String, Object>> teacherSubmissionAttachments(@Param("submissionId") long submissionId,
                                                            @Param("teacherId") long teacherId);

    @Select("""
            SELECT c.id,c.code,c.name,c.term,c.grade,c.cover_image AS coverImage,
                   c.begin_date AS beginDate,c.end_date AS endDate,t.name AS teacherName
            FROM student_course sc JOIN course c ON c.id=sc.course_id JOIN teacher_users t ON t.id=c.teacher_id
            WHERE sc.student_id=#{studentId} AND sc.status='ACTIVE' AND c.status='ACTIVE' ORDER BY c.id DESC
            """)
    List<Map<String, Object>> studentCourses(long studentId);

    @Select("""
            SELECT a.id,a.title,a.description,a.deadline,a.published_at AS publishedAt,a.status,a.total_score AS totalScore,
                   a.standard_group_size AS standardGroupSize,
                   FALSE AS teamFormation,
                   EXISTS(SELECT 1 FROM scoring_run sr JOIN group_member gm ON gm.group_id=sr.group_id
                          WHERE sr.assignment_id=a.id AND sr.status='PUBLISHED'
                            AND gm.student_id=#{studentId} AND gm.status='ACTIVE') AS scorePublished,
                   EXISTS(SELECT 1 FROM submission s JOIN group_member gm ON gm.group_id=s.group_id
                          WHERE s.assignment_id=a.id AND s.is_latest=1 AND s.status <> 'DRAFT'
                            AND gm.student_id=#{studentId} AND gm.status='ACTIVE') AS submitted
            FROM assignment a JOIN student_course sc ON sc.course_id=a.course_id
            WHERE sc.student_id=#{studentId} AND sc.status='ACTIVE' AND a.course_id=#{courseId}
              AND a.status IN ('PUBLISHED','CLOSED') ORDER BY a.deadline
            """)
    List<Map<String, Object>> studentAssignments(@Param("courseId") long courseId, @Param("studentId") long studentId);

    @Select("""
            SELECT a.id,a.title,a.description,a.deadline,a.published_at AS publishedAt,a.total_score AS totalScore,
                   a.standard_group_size AS standardGroupSize,
                   g.id AS groupId,g.name AS groupName,gm.role AS memberRole,
                   sub.content,sub.file_path AS filePath,sub.submit_note AS submitNote,
                   sub.status AS submissionStatus,sub.submitter_id AS submitterId,
                   sub.submit_time AS submitTime,sub.teacher_score AS teacherScore,
                   sub.teacher_comment AS teacherComment,
                   (sub.status IS NOT NULL AND sub.status <> 'DRAFT') AS submitted,
                   (sub.is_score_published=1 OR EXISTS(SELECT 1 FROM scoring_run sr
                          WHERE sr.assignment_id=a.id AND sr.group_id=g.id AND sr.status='PUBLISHED')) AS scorePublished
            FROM assignment a JOIN student_course sc ON sc.course_id=a.course_id
            LEFT JOIN group_member gm ON gm.id=(
                   SELECT MAX(gm2.id) FROM group_member gm2 JOIN group_table gt ON gt.id=gm2.group_id
                   WHERE gm2.student_id=#{studentId} AND gm2.status='ACTIVE'
                     AND gt.assignment_id=#{assignmentId} AND gt.team_status NOT IN ('DISSOLVED','ARCHIVED'))
            LEFT JOIN group_table g ON g.id=gm.group_id
            LEFT JOIN submission sub ON sub.assignment_id=a.id AND sub.group_id=g.id AND sub.is_latest=1
            WHERE a.id=#{assignmentId} AND sc.student_id=#{studentId} AND sc.status='ACTIVE'
              AND a.status IN ('PUBLISHED','CLOSED')
            LIMIT 1
            """)
    Map<String, Object> studentAssignmentDetail(@Param("assignmentId") long assignmentId,
                                                @Param("studentId") long studentId);

    @Select("SELECT id,part_name AS name,part_description AS description,weight FROM assignment_parts WHERE assignment_id=#{assignmentId} ORDER BY sort_order,id")
    List<Map<String,Object>> studentAssignmentParts(long assignmentId);

    /**
     * The attachment list is resolved from the same group as the detail view, so members of
     * a team always see exactly the attachments of their own current submission.
     */
    @Select("SELECT sa.id,sa.storage_key AS storageKey,sa.original_name AS originalName,sa.file_size AS fileSize,sa.created_at AS createdAt FROM submission_attachment sa JOIN submission s ON s.id=sa.submission_id WHERE s.assignment_id=#{assignmentId} AND s.group_id=#{groupId} AND s.is_latest=1 ORDER BY sa.id")
    List<Map<String,Object>> studentSubmissionAttachments(@Param("assignmentId") long assignmentId,@Param("groupId") long groupId);

    /**
     * Attachments stay editable for the whole submission window, including a re-submission
     * (SUBMITTED/RETURNED). Only graded or published submissions are frozen. The group is
     * resolved once by TeachingService.studentGroup, so a member cannot remove another
     * team's attachment.
     */
    @Delete("""
            DELETE sa FROM submission_attachment sa JOIN submission s ON s.id=sa.submission_id
            WHERE sa.id=#{attachmentId} AND s.assignment_id=#{assignmentId}
              AND s.group_id=#{groupId} AND s.is_latest=1
              AND s.status IN ('DRAFT','SUBMITTED','RETURNED')
              AND COALESCE(s.is_score_published,0)=0 AND s.teacher_score IS NULL
            """)
    int deleteStudentAttachment(@Param("attachmentId") long attachmentId,@Param("assignmentId") long assignmentId,@Param("groupId") long groupId);

    @Select("SELECT id FROM submission WHERE assignment_id=#{assignmentId} AND group_id=#{groupId} AND is_latest=1")
    Long latestSubmissionId(@Param("assignmentId") long assignmentId,@Param("groupId") long groupId);

    @Insert("""
            INSERT INTO submission_attachment(submission_id,storage_key,original_name,file_size)
            VALUES(#{submissionId},#{storageKey},#{originalName},#{fileSize})
            ON DUPLICATE KEY UPDATE original_name=VALUES(original_name),file_size=VALUES(file_size)
            """)
    int insertAttachment(@Param("submissionId") long submissionId,@Param("storageKey") String storageKey,@Param("originalName") String originalName,@Param("fileSize") long fileSize);

    @Select("""
            SELECT g.id,g.name,g.assignment_id AS assignmentId,g.team_status AS teamStatus,
                   g.leader_student_id AS leaderStudentId
            FROM group_member gm JOIN group_table g ON g.id=gm.group_id
            WHERE gm.student_id=#{studentId} AND gm.status='ACTIVE' ORDER BY g.id DESC
            """)
    List<Map<String, Object>> studentGroups(long studentId);

    @Select("""
            SELECT g.id,g.name,CAST(SUBSTRING(g.name,2,LENGTH(g.name)-3) AS UNSIGNED) AS groupNo,
                   g.max_members AS maxMembers,COUNT(gm.id) AS memberCount,
                   COALESCE((SELECT su.name FROM student_users su WHERE su.id=g.leader_student_id),
                     (SELECT member.name FROM group_member gm2
                      JOIN student_users member ON member.id=gm2.student_id
                      WHERE gm2.group_id=g.id AND gm2.status='ACTIVE' AND gm2.role='LEADER'
                      ORDER BY gm2.id LIMIT 1)) AS leaderName,
                   EXISTS(SELECT 1 FROM submission s WHERE s.group_id=g.id AND s.assignment_id=g.assignment_id
                          AND s.is_latest=1 AND (s.status='GRADED' OR s.is_score_published=1)) AS gradingLocked
            FROM group_table g LEFT JOIN group_member gm ON gm.group_id=g.id AND gm.status='ACTIVE'
            WHERE g.assignment_id=#{assignmentId} AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')
            GROUP BY g.id ORDER BY g.id
            """)
    List<Map<String,Object>> studentAssignmentGroups(long assignmentId);

    @Select("SELECT role FROM group_member WHERE group_id=#{groupId} AND student_id=#{studentId} AND status='ACTIVE'")
    String activeGroupMemberRole(@Param("groupId") long groupId,@Param("studentId") long studentId);

    @Update("UPDATE group_member SET status='LEFT',left_time=CURRENT_TIMESTAMP,update_time=CURRENT_TIMESTAMP WHERE group_id=#{groupId} AND student_id=#{studentId} AND status='ACTIVE'")
    int leaveStudentGroup(@Param("groupId") long groupId,@Param("studentId") long studentId);

    @Select("SELECT id FROM assignment WHERE id=#{assignmentId} FOR UPDATE")
    Long lockAssignmentTeams(long assignmentId);

    @Select("""
            SELECT COUNT(*) FROM submission
            WHERE assignment_id=#{assignmentId} AND group_id=#{groupId} AND is_latest=1
              AND (status='GRADED' OR is_score_published=1)
            """)
    int gradedGroupSubmission(@Param("assignmentId") long assignmentId, @Param("groupId") long groupId);

    @Update("""
            UPDATE workload_set SET status='SUPERSEDED',updated_at=CURRENT_TIMESTAMP
            WHERE assignment_id=#{assignmentId} AND group_id=#{groupId}
              AND status IN ('DRAFT','PENDING_CONFIRMATION','CONFIRMED','LOCKED')
            """)
    int supersedeGroupWorkloads(@Param("assignmentId") long assignmentId, @Param("groupId") long groupId);

    @Select("""
            SELECT COUNT(*) FROM workload_set
            WHERE assignment_id=#{assignmentId} AND group_id=#{groupId} AND status='LOCKED'
            """)
    int lockedWorkloadCount(@Param("assignmentId") long assignmentId, @Param("groupId") long groupId);

    @Select("SELECT student_id FROM group_member WHERE group_id=#{groupId} AND status='ACTIVE' ORDER BY joined_at,id LIMIT 1")
    Long nextGroupLeader(long groupId);

    @Update("UPDATE group_member SET role='LEADER',update_time=CURRENT_TIMESTAMP WHERE group_id=#{groupId} AND student_id=#{studentId} AND status='ACTIVE'")
    int promoteGroupLeader(@Param("groupId") long groupId,@Param("studentId") long studentId);

    @Update("UPDATE group_table SET leader_student_id=#{studentId},update_time=CURRENT_TIMESTAMP WHERE id=#{groupId}")
    int updateGroupLeader(@Param("groupId") long groupId,@Param("studentId") long studentId);

    @Update("UPDATE group_table SET member_count=(SELECT COUNT(*) FROM group_member WHERE group_id=#{groupId} AND status='ACTIVE'),current_members=(SELECT COUNT(*) FROM group_member WHERE group_id=#{groupId} AND status='ACTIVE'),update_time=CURRENT_TIMESTAMP WHERE id=#{groupId}")
    int syncGroupMemberCount(long groupId);

    @Update("UPDATE group_table SET team_status='DISSOLVED',leader_student_id=NULL,member_count=0,current_members=0,update_time=CURRENT_TIMESTAMP WHERE id=#{groupId} AND NOT EXISTS (SELECT 1 FROM group_member WHERE group_id=#{groupId} AND status='ACTIVE')")
    int dissolveEmptyGroup(long groupId);

    @Select("SELECT standard_group_size FROM assignment WHERE id=#{assignmentId} AND status IN ('PUBLISHED','CLOSED')")
    Integer studentAssignmentGroupSize(long assignmentId);

    @Select("""
            SELECT COALESCE(MAX(CAST(REGEXP_SUBSTR(name, '[0-9]+') AS UNSIGNED)), 0) + 1
            FROM group_table WHERE assignment_id=#{assignmentId}
            """)
    int nextGroupNo(long assignmentId);

    @Select("""
            SELECT g.id,g.name FROM group_table g
            WHERE g.assignment_id=#{assignmentId} AND g.team_status='DISSOLVED'
              AND NOT EXISTS (SELECT 1 FROM submission s WHERE s.group_id=g.id)
              AND NOT EXISTS (SELECT 1 FROM scoring_run sr WHERE sr.group_id=g.id)
              AND NOT EXISTS (SELECT 1 FROM workload_set ws WHERE ws.group_id=g.id)
              AND NOT EXISTS (SELECT 1 FROM group_member gm WHERE gm.group_id=g.id AND gm.status='ACTIVE')
            ORDER BY CAST(REGEXP_SUBSTR(g.name, '[0-9]+') AS UNSIGNED),g.id
            LIMIT 1 FOR UPDATE
            """)
    Map<String,Object> reusableStudentGroup(long assignmentId);

    @Update("""
            UPDATE group_table SET leader_student_id=#{studentId},member_count=1,current_members=1,
              status=1,team_status='FORMING',max_members=#{maxMembers},join_method='FREE',update_time=CURRENT_TIMESTAMP
            WHERE id=#{groupId} AND team_status='DISSOLVED'
            """)
    int reactivateStudentGroup(@Param("groupId") long groupId,@Param("studentId") long studentId,
                               @Param("maxMembers") int maxMembers);

    @Insert("INSERT INTO group_table(name,course_id,assignment_id,leader_student_id,member_count,current_members,status,team_status,max_members,join_method,create_time,update_time) VALUES(#{name},#{courseId},#{assignmentId},#{studentId},1,1,1,'FORMING',#{maxMembers},'FREE',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)")
    int insertStudentGroup(@Param("name") String name,@Param("courseId") long courseId,@Param("assignmentId") long assignmentId,@Param("studentId") long studentId,@Param("maxMembers") int maxMembers);

    @Select("SELECT LAST_INSERT_ID()") long lastGroupId();

    @Insert("INSERT INTO group_member(group_id,assignment_id,student_id,role,status,joined_at) VALUES(#{groupId},#{assignmentId},#{studentId},'LEADER','ACTIVE',CURRENT_TIMESTAMP)")
    int insertStudentLeader(@Param("groupId") long groupId,@Param("assignmentId") long assignmentId,@Param("studentId") long studentId);

    @Insert("""
            INSERT INTO group_member(group_id,assignment_id,student_id,role,status,joined_at)
            VALUES(#{groupId},#{assignmentId},#{studentId},'LEADER','ACTIVE',CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE role='LEADER',status='ACTIVE',joined_at=CURRENT_TIMESTAMP,
              left_time=NULL,update_time=CURRENT_TIMESTAMP
            """)
    int upsertStudentLeader(@Param("groupId") long groupId,@Param("assignmentId") long assignmentId,
                            @Param("studentId") long studentId);

    @Select("SELECT g.id,g.course_id AS courseId,g.max_members AS maxMembers FROM group_table g WHERE g.assignment_id=#{assignmentId} AND g.name=#{name} AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')")
    Map<String,Object> findStudentGroup(@Param("assignmentId") long assignmentId,@Param("name") String name);

    @Select("SELECT COUNT(*) FROM group_member WHERE group_id=#{groupId} AND status='ACTIVE'") int activeGroupMemberCount(long groupId);

    @Insert("INSERT INTO group_member(group_id,assignment_id,student_id,role,status,joined_at) VALUES(#{groupId},#{assignmentId},#{studentId},'MEMBER','ACTIVE',CURRENT_TIMESTAMP)")
    int joinStudentGroup(@Param("groupId") long groupId,@Param("assignmentId") long assignmentId,@Param("studentId") long studentId);

    @Update("UPDATE group_member SET role='MEMBER',status='ACTIVE',joined_at=CURRENT_TIMESTAMP,left_time=NULL,update_time=CURRENT_TIMESTAMP WHERE group_id=#{groupId} AND assignment_id=#{assignmentId} AND student_id=#{studentId} AND status='LEFT'")
    int reactivateStudentGroupMember(@Param("groupId") long groupId,@Param("assignmentId") long assignmentId,@Param("studentId") long studentId);

    @Select("""
            SELECT COUNT(*) FROM group_member gm JOIN group_table g ON g.id=gm.group_id
            WHERE gm.group_id=#{groupId} AND gm.student_id=#{studentId} AND gm.status='ACTIVE'
              AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')
            """)
    int studentOwnsGroup(@Param("groupId") long groupId, @Param("studentId") long studentId);

    @Select("""
            SELECT g.id FROM group_table g JOIN group_member gm ON gm.group_id=g.id
            WHERE g.assignment_id=#{assignmentId} AND g.team_status NOT IN ('DISSOLVED','ARCHIVED')
              AND gm.student_id=#{studentId} AND gm.status='ACTIVE'
            ORDER BY gm.id DESC LIMIT 1
            """)
    Long studentGroup(@Param("assignmentId") long assignmentId, @Param("studentId") long studentId);

    @Select("SELECT id FROM assignment_parts WHERE assignment_id=#{assignmentId} ORDER BY sort_order,id")
    List<Long> assignmentPartIds(long assignmentId);

    @Select("SELECT a.course_id FROM assignment a JOIN student_course sc ON sc.course_id=a.course_id AND sc.student_id=#{studentId} AND sc.status='ACTIVE' WHERE a.id=#{assignmentId} AND a.status IN ('PUBLISHED','CLOSED')")
    Long assignmentCourseForStudent(@Param("assignmentId") long assignmentId,@Param("studentId") long studentId);

    @Select("""
            SELECT status,is_score_published AS isScorePublished
            FROM submission WHERE assignment_id=#{assignmentId} AND group_id=#{groupId} AND is_latest=1
            FOR UPDATE
            """)
    Map<String, Object> lockSubmission(@Param("assignmentId") long assignmentId,
                                       @Param("groupId") long groupId);

    @Insert("""
            INSERT INTO submission(assignment_id,group_id,submitter_id,content,file_path,submit_note,submit_time,status,
              created_at,updated_at)
            VALUES(#{assignmentId},#{groupId},#{studentId},#{r.content},#{r.filePath},#{r.note},CURRENT_TIMESTAMP,
              'SUBMITTED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE submitter_id=VALUES(submitter_id),content=VALUES(content),file_path=VALUES(file_path),
              submit_note=VALUES(submit_note),submit_time=CURRENT_TIMESTAMP,status='SUBMITTED',
              teacher_score=NULL,teacher_comment=NULL,graded_by=NULL,graded_time=NULL,is_score_published=0,
              updated_at=CURRENT_TIMESTAMP
            """)
    int upsertSubmission(@Param("assignmentId") long assignmentId, @Param("groupId") long groupId,
                         @Param("studentId") long studentId, @Param("r") StudentSubmissionRequest request);

    @Insert("""
            INSERT INTO submission(assignment_id,group_id,submitter_id,content,submit_note,submit_time,status,
              created_at,updated_at)
            VALUES(#{assignmentId},#{groupId},#{studentId},'',NULL,CURRENT_TIMESTAMP,'DRAFT',
              CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE updated_at=CURRENT_TIMESTAMP
            """)
    int ensureDraftSubmission(@Param("assignmentId") long assignmentId, @Param("groupId") long groupId,
                              @Param("studentId") long studentId);

    @Select("SELECT COUNT(*) FROM submission_attachment WHERE submission_id=#{submissionId}")
    int attachmentCount(long submissionId);

    @Select("SELECT deadline FROM assignment WHERE id=#{assignmentId} AND status='PUBLISHED'")
    LocalDateTime assignmentDeadline(long assignmentId);

    @Select("SELECT published_at FROM assignment WHERE id=#{assignmentId} AND status IN ('PUBLISHED','CLOSED')")
    LocalDateTime assignmentPublishedAt(long assignmentId);

    /**
     * There is no separate team-formation window anymore. Grouping, workload allocation and
     * submission all share one window: from publication until the assignment deadline.
     * Returns 1 when the deadline has passed (or is missing), 0 while the window is open.
     */
    @Select("SELECT COUNT(*) FROM assignment WHERE id=#{assignmentId} AND (deadline IS NULL OR deadline <= CURRENT_TIMESTAMP)")
    int expiredAssignmentCount(long assignmentId);
}

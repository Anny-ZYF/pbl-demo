<template>
  <div class="teacher-home">
    <div class="breadcrumb"><button type="button" @click="router.push('/teacher/courses')">课程中心</button><span>&gt;</span><strong>{{ currentCourse?.name || '课程工作台' }}</strong></div>
    <div v-if="errorMessage" class="error-box">{{ errorMessage }}</div>
    <section class="hero-card" aria-label="课程概览">
      <img class="hero-bg" :src="heroBanner" alt="" aria-hidden="true" />
      <div class="hero-copy">
        <div class="hero-title-row">
          <h1>{{ currentCourse?.name || '课程工作台' }}</h1>
          <span v-if="courseStatus" class="hero-badge" :class="`hero-badge--${courseStatus.tone}`">{{ courseStatus.label }}</span>
        </div>
        <p v-if="courseMeta" class="hero-meta">{{ courseMeta }}</p>
      </div>
    </section>
    <div class="stats-grid">
      <div class="stat-card stat-blue">
        <span class="stat-icon"><el-icon><FolderOpened /></el-icon></span>
        <div class="stat-text"><small>进行中项目</small><strong>{{ activeAssignments }}</strong></div>
      </div>
      <div class="stat-card stat-purple">
        <span class="stat-icon"><el-icon><User /></el-icon></span>
        <div class="stat-text"><small>总学生数</small><strong>{{ students.length }}</strong></div>
      </div>
      <div class="stat-card stat-orange">
        <span class="stat-icon"><el-icon><EditPen /></el-icon></span>
        <div class="stat-text"><small>待批改任务</small><strong>{{ pendingSubmissions }}</strong></div>
      </div>
    </div>
    <div v-if="loading" class="loading-box">正在加载课程数据…</div>
    <div v-else class="content-grid">
      <section class="panel project-progress">
        <div class="section-header">
          <h2>作业进度</h2>
          <span>{{ assignments.length }} 个作业</span>
        </div>
        <div v-if="recentFourAssignments.length" class="progress-list">
          <div
            v-for="item in recentFourAssignments"
            :key="item.id"
            class="progress-item"
            role="link"
            tabindex="0"
            :aria-label="`查看「${item.title}」的作业情况`"
            :title="`进入「${item.title}」的查看作业`"
            @click="openAssignment(item)"
            @keydown.enter.prevent="openAssignment(item)"
            @keydown.space.prevent="openAssignment(item)"
          >
            <div class="progress-title">
              <strong>{{ item.title }}</strong>
              <span class="progress-value">{{ assignmentProgress(item) }}%<i>›</i></span>
            </div>
            <div class="progress-track">
              <span :style="{ width: `${assignmentProgress(item)}%` }"></span>
            </div>
            <div class="progress-meta">
              <span>{{ assignmentProgress(item) >= 100 ? '已完成' : '进行中' }}</span>
              <span>{{ remainingDays(item.deadline) }}</span>
            </div>
          </div>
        </div>
        <el-empty v-else description="暂无作业进度数据" />
      </section>
      <section class="panel tasks">
        <div class="section-header">
          <h2>待办任务</h2>
          <span>{{ pendingSubmissions }} 项</span>
        </div>
        <div v-if="pendingAssignments.length" class="list">
          <div v-for="item in pendingAssignments" :key="item.id" class="task-item">
            <span class="check"></span>
            <div>
              <strong>{{ item.title }}</strong>
              <small>待批改 {{ pendingReviewCount(item) }} 份</small>
            </div>
            <em>{{ formatDate(item.deadline) }}</em>
          </div>
        </div>
        <el-empty v-else description="暂无待办任务" />
      </section>
    </div>
    <section class="panel visualization">
      <div class="section-header">
        <h2>核心数据可视化</h2>
        <span>基于当前有效提交</span>
      </div>
      <div class="charts-container">
        <div>
          <h3>作业提交情况</h3>
          <div v-if="hasSubmissionData" class="chart-box">
            <canvas ref="submissionCanvas"></canvas>
          </div>
          <el-empty v-else description="暂无提交数据" />
        </div>
        <div>
          <h3>团队教师评分分布</h3>
          <div v-if="hasGradeData" class="chart-box">
            <canvas ref="gradeCanvas"></canvas>
          </div>
          <el-empty v-else description="暂无已批改成绩" />
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElEmpty } from 'element-plus'
import { FolderOpened, User, EditPen } from '@element-plus/icons-vue'
import { Chart } from 'chart.js/auto'
import heroBanner from '@/assets/teacher-hero-v2-wide-6p7.webp'
import { getAssignments, getCourses, getStudents, getSubmissions } from '@/api/teacher'
import { getErrorMessage } from '@/api/response'
import { useAuthStore } from '@/stores/auth'
import { pinia } from '@/stores'
import {
  assignmentProgress,
  gradedTeamScores,
  pendingReviewAssignments,
  pendingReviewCount,
  pendingReviewTotal,
  scoreBuckets,
  submissionTotals
} from '@/utils/teacherDashboard'

const route = useRoute(); const router = useRouter(); const auth = useAuthStore(pinia)
const courses = ref([]); const assignments = ref([]); const students = ref([]); const submissions = ref([]); const loading = ref(false); const errorMessage = ref('')
const submissionCanvas = ref(null); const gradeCanvas = ref(null); let submissionChart; let gradeChart
const currentCourse = computed(() => courses.value.find((item) => String(item.id) === String(route.params.courseId)))
const teacherName = computed(() => auth.user?.displayName || auth.user?.name || '教师')
// 横幅只展示真实课程字段；作业数、学生数、待批改数统一由下方统计卡呈现，横幅不重复。
const courseMeta = computed(() => [currentCourse.value?.code, currentCourse.value?.term].filter(Boolean).join('  ·  '))
const courseStatus = computed(() => {
  const course = currentCourse.value
  if (!course?.beginDate && !course?.endDate) return null
  const today = new Date(); today.setHours(0, 0, 0, 0)
  const begin = course.beginDate ? new Date(course.beginDate) : null
  const end = course.endDate ? new Date(course.endDate) : null
  const valid = (date) => date && !Number.isNaN(date.getTime())
  if (!valid(begin) && !valid(end)) return null
  if (valid(begin) && today < begin) return { label: '未开始', tone: 'upcoming' }
  if (valid(end) && today > end) return { label: '已结束', tone: 'closed' }
  return { label: '进行中', tone: 'active' }
})
const activeAssignments = computed(() => assignments.value.filter((item) => ['PUBLISHED', 'ACTIVE'].includes(item.status)).length)
const pendingSubmissions = computed(() => pendingReviewTotal(assignments.value))
const pendingAssignments = computed(() => pendingReviewAssignments(assignments.value))
const submissionSummary = computed(() => submissionTotals(assignments.value))
const hasSubmissionData = computed(() => submissionSummary.value.total > 0)
const gradedScores = computed(() => gradedTeamScores(submissions.value))
const hasGradeData = computed(() => gradedScores.value.length > 0)

// ========== 新增：按发布时间倒序，取最近4条 ==========
// 注意：如果你的字段不是 createTime，改成你存发布时间的字段，比如 publishTime
const recentFourAssignments = computed(() => {
  return [...assignments.value]
    .sort((a, b) => new Date(b.createTime) - new Date(a.createTime))
    .slice(0, 4)
})

// 进度条目直接进「查看作业」：工作台看的是整体进度，下一步动作通常是看这一项作业的组队与提交情况。
const openAssignment = (item) => router.push({ name: 'teacher-assignment-grading', params: { courseId: route.params.courseId, assignmentId: item.id } })
const remainingDays = (value) => { if (!value) return '未设置截止日期'; const days = Math.ceil((new Date(value).getTime() - Date.now()) / 86400000); return days > 0 ? `${days}天剩余` : '已截止' }
const formatDate = (value) => value ? new Date(value).toLocaleDateString('zh-CN') : '未设置'
const destroyCharts = () => { submissionChart?.destroy(); gradeChart?.destroy() }
const buildCharts = async () => {
  await nextTick(); destroyCharts()
  const { submitted, waiting } = submissionSummary.value
  if (submissionCanvas.value) submissionChart = new Chart(submissionCanvas.value, { type: 'doughnut', data: { labels: ['已提交', '待提交'], datasets: [{ data: [submitted, waiting], backgroundColor: ['#3479df','#e4edf6'] }] }, options: { responsive: true, maintainAspectRatio: false } })
  if (gradeCanvas.value && hasGradeData.value) { gradeChart = new Chart(gradeCanvas.value, { type: 'bar', data: { labels: ['0-60','60-75','75-90','90-100'], datasets: [{ label: '团队数（教师评分）', data: scoreBuckets(gradedScores.value), backgroundColor: '#3479df' }] }, options: { responsive: true, maintainAspectRatio: false, scales: { y: { beginAtZero: true, ticks: { precision: 0 } } } } }) }
}
const loadDashboard = async () => { loading.value = true; errorMessage.value = ''; try { courses.value = await getCourses(); const courseId = route.params.courseId; assignments.value = await getAssignments(courseId); students.value = await getStudents(courseId); const results = await Promise.all(assignments.value.map((item) => getSubmissions(item.id).catch(() => []))); submissions.value = results.flat(); await buildCharts() } catch (error) { errorMessage.value = getErrorMessage(error, '课程首页加载失败，请稍后重试') } finally { loading.value = false } }
onMounted(loadDashboard); onBeforeUnmount(destroyCharts)
</script>

<style scoped>
.teacher-home{padding:0}
.breadcrumb{display:flex;gap:8px;align-items:center;margin-bottom:18px;color:#7c8da0;font-size:13px}
.breadcrumb button{padding:0;border:0;color:inherit;background:transparent;cursor:pointer}
.breadcrumb button:hover{color:#3479df}
.breadcrumb strong{color:#243f72}
.error-box{margin-bottom:16px;padding:13px 16px;border:1px solid #f4c7c7;border-radius:12px;color:#b42318;background:#fff5f5}
.loading-box{padding:26px;border:1px solid #e1eaf4;border-radius:13px;color:#64748b;background:#fff;text-align:center;box-shadow:0 4px 15px #263b830d}

/* 顶部横幅：整张浅色素材铺满，深色文字叠在左侧留白区 */
.hero-card{position:relative;display:flex;align-items:center;justify-content:space-between;min-height:172px;overflow:hidden;margin-bottom:17px;padding:0 0 0 30px;border:1px solid #dce8f8;border-radius:15px;background:linear-gradient(110deg,#f0f7ff,#dbeaff);box-shadow:0 7px 20px #35679812}
.hero-bg{position:absolute;inset:0;display:block;width:100%;height:100%;object-fit:cover;object-position:center center}
.hero-copy{position:relative;z-index:1;display:flex;flex-direction:column;justify-content:center;min-width:0;flex:1;padding:20px 0}
.hero-eyebrow{margin:0 0 8px;color:#397ac8;font-size:10px;font-weight:800;letter-spacing:1.6px}
.hero-title-row{display:flex;flex-wrap:wrap;align-items:center;gap:12px}
.hero-title-row h1{margin:0;color:#19386c;font-size:26px}
.hero-badge{padding:4px 11px;border-radius:999px;font-size:12px;font-weight:600}
.hero-badge--active{color:#1d6f5a;background:#e3f6ef}
.hero-badge--upcoming{color:#4a648c;background:#eaf1fb}
.hero-badge--closed{color:#7a8698;background:#eef1f5}
.hero-meta{margin:10px 0 0;color:#526982;font-size:13px}

/* 三张统计卡：学生端 stat-card 语言 */
.stats-grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px;margin-bottom:17px}
.stat-card{display:flex;align-items:center;gap:14px;padding:16px 18px;border:1px solid #e1eaf4;border-radius:12px;background:#fff;box-shadow:0 4px 14px #263b830d}
.stat-icon{display:grid;width:42px;height:42px;flex:0 0 42px;place-items:center;border-radius:12px;color:#fff;font-size:20px}
.stat-blue .stat-icon{background:#3479df}
.stat-purple .stat-icon{background:#7650d8}
.stat-orange .stat-icon{background:#eda52b}
.stat-text{display:grid;gap:5px;min-width:0}
.stat-text small{color:#7c8da0;font-size:12px}
.stat-text strong{color:#172e5b;font-size:22px;line-height:1.1}

/* 面板与分区标题 */
.content-grid{display:grid;grid-template-columns:minmax(0,2fr) minmax(280px,1fr);gap:17px;margin-bottom:17px}
.panel{overflow:hidden;border:1px solid #e1eaf4;border-radius:13px;background:#fff;box-shadow:0 4px 15px #263b830d}
.section-header{display:flex;align-items:center;justify-content:space-between;padding:17px 19px;border-bottom:1px solid #edf2f7}
.section-header h2{margin:0;color:#243f72;font-size:15px}
.section-header span{color:#4b83c9;font-size:12px}

/* 作业进度 */
.progress-list{padding:8px 20px 16px}
.progress-item{margin:0 -20px;padding:16px 20px;border-bottom:1px solid #edf2f7;cursor:pointer;transition:background .15s}
.progress-item:hover{background:#f6faff}
.progress-item:focus-visible{outline:2px solid #3479df;outline-offset:-2px;border-radius:6px}
.progress-item:last-child{border-bottom:0}
.progress-title,.progress-meta{display:flex;align-items:center;justify-content:space-between}
.progress-title strong{color:#405675;font-size:15px}
.progress-title span{color:#4b83c9;font-size:14px}
.progress-value{display:inline-flex;align-items:center;gap:6px;flex:0 0 auto}
.progress-value i{color:#a8bccf;font-size:17px;font-style:normal;line-height:1;transition:transform .15s,color .15s}
.progress-item:hover .progress-title strong{color:#2d70d0}
.progress-item:hover .progress-value i{color:#2d70d0;transform:translateX(3px)}
.progress-track{height:8px;margin:14px 0 8px;border-radius:999px;background:#e4edf6}
.progress-track span{display:block;height:100%;border-radius:999px;background:#3479df;transition:width .3s ease}
.progress-meta{color:#8a9aad;font-size:12px}

/* 待办任务 */
.task-item{display:flex;align-items:center;gap:10px;padding:14px 18px;border-bottom:1px solid #edf2f7}
.check{width:14px;height:14px;border:1px solid #cbdced;border-radius:4px}
.task-item div{display:grid;flex:1;gap:5px}
.task-item strong{color:#405675;font-size:13px}
.task-item small,.task-item em{color:#8a9aad;font-size:11px}
.task-item em{font-style:normal}

/* 图表区 */
.visualization{margin-bottom:17px}
.charts-container{display:grid;grid-template-columns:1fr 1fr;gap:24px;padding:20px}
.charts-container h3{margin:0;text-align:center;color:#405675;font-size:14px}
.chart-box{position:relative;height:260px;padding:18px 20px}

@media(max-width:900px){.content-grid,.charts-container{grid-template-columns:1fr}}
@media(max-width:760px){.hero-card{padding:0 0 0 20px}.hero-bg{object-position:100% 50%}.hero-title-row h1{font-size:22px}.stats-grid{grid-template-columns:1fr}}
</style>

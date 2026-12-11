<template>
  <section class="course-center-page">
    <header class="course-center-header">
      <div>
        <h1>我的授课课程</h1>
        <p>选择一门课程进入课程工作区，管理作业、团队与评分。</p>
      </div>
      <div class="course-center-header__actions">
        <el-button type="primary" @click="openCreateDialog">
          <el-icon><Plus /></el-icon>
          新建课程
        </el-button>
        <el-button :loading="loading" @click="loadCourses">
          <el-icon><Refresh /></el-icon>
          刷新课程
        </el-button>
      </div>
    </header>

    <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" class="course-alert" />
    <el-skeleton v-if="loading" :rows="6" animated />
    <el-empty v-else-if="!courses.length" description="暂时没有授课课程" />

    <div v-else class="course-grid">
      <div v-for="course in courses" :key="course.id" class="course-card-wrap">
        <button class="course-card" type="button" @click="openCourse(course)">
          <CourseCover :course="course" />
          <div class="course-card__body">
            <span class="course-card__code">{{ course.code || '未设置课程代码' }}</span>
            <h2>{{ course.name || '未命名课程' }}</h2>
            <div class="course-card__meta">
              <span>{{ course.term || '未设置学期' }}</span>
              <span>{{ course.studentCount ?? 0 }} 名学生</span>
            </div>
            <span class="course-card__action">进入课程工作区 <el-icon><ArrowRight /></el-icon></span>
          </div>
        </button>
        <el-button
          class="course-card__delete"
          :class="{ 'is-deleting': deletingId === course.id }"
          circle
          :loading="deletingId === course.id"
          :aria-label="`删除课程 ${course.name || '未命名课程'}`"
          title="删除课程"
          @click.stop="confirmDelete(course)"
        >
          <el-icon><Delete /></el-icon>
        </el-button>
      </div>
    </div>

    <el-dialog v-model="dialogVisible" title="新建课程" width="520px" @closed="resetForm">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="课程名称" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="请输入课程名称" />
        </el-form-item>
        <el-form-item label="学期" prop="term">
          <el-select v-model="form.term" placeholder="请选择学期" class="term-select">
            <el-option v-for="item in terms" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>
        <el-form-item label="年级" prop="grade">
          <el-input v-model="form.grade" maxlength="4" placeholder="例如 2026" />
        </el-form-item>
        <el-form-item label="课程封面（可选）">
          <div class="cover-editor">
            <div v-if="form.coverImage" class="cover-preview">
              <img :src="form.coverImage" alt="课程封面预览" />
            </div>
            <div class="cover-actions">
              <el-upload
                ref="coverUploadRef"
                :auto-upload="false"
                :show-file-list="false"
                :limit="1"
                accept="image/png,image/jpeg,image/webp"
                :on-change="handleCoverChange"
              >
                <el-button>
                  <el-icon><Picture /></el-icon>
                  {{ form.coverImage ? '更换图片' : '选择图片' }}
                </el-button>
              </el-upload>
              <el-button v-if="form.coverImage" text @click="removeCover">移除图片</el-button>
            </div>
            <div class="cover-tip">支持 JPG / PNG / WebP，选图后可自行拖动裁剪并自动压缩；不添加图片则卡片顶部显示课程名称。</div>
            <div v-if="coverError" class="cover-error">{{ coverError }}</div>
          </div>
        </el-form-item>
        <el-form-item label="课程代码">
          <div class="code-hint">创建时自动生成 8 位课程代码（4 个大写字母与 4 个数字随机排列），无需填写</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCourse">创建课程</el-button>
      </template>
    </el-dialog>

    <CourseCoverCropper
      v-model="cropVisible"
      :image-url="cropImageUrl"
      @confirm="onCropConfirm"
      @error="onCropError"
      @closed="onCropClosed"
    />
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElAlert, ElButton, ElDialog, ElEmpty, ElForm, ElFormItem, ElIcon, ElInput, ElSelect, ElOption, ElMessage, ElMessageBox, ElSkeleton, ElUpload } from 'element-plus'
import { ArrowRight, Delete, Picture, Plus, Refresh } from '@element-plus/icons-vue'
import { useRouter } from 'vue-router'
import { createCourse, deleteCourse, getCourses } from '@/api/teacher'
import { getErrorMessage } from '@/api/response'
import { termOptions } from '@/utils/term'
import { assertSupportedCoverFile } from '@/utils/courseCover'
import CourseCover from '@/components/CourseCover.vue'
import CourseCoverCropper from '@/components/teacher/CourseCoverCropper.vue'

const router = useRouter()
const courses = ref([])
const loading = ref(false)
const errorMessage = ref('')
const dialogVisible = ref(false)
const submitting = ref(false)
const deletingId = ref(null)
const formRef = ref(null)
const coverUploadRef = ref(null)
const coverError = ref('')
const cropVisible = ref(false)
const cropImageUrl = ref('')
const pendingCoverUrl = ref('')
const terms = ref([])
const emptyForm = () => ({ name: '', term: '', grade: '', coverImage: '' })
const form = ref(emptyForm())
const rules = {
  name: [{ required: true, message: '请输入课程名称', trigger: 'blur' }],
  term: [{ required: true, message: '请选择学期', trigger: 'change' }]
}

const loadCourses = async () => {
  loading.value = true
  errorMessage.value = ''
  try {
    const data = await getCourses()
    courses.value = Array.isArray(data) ? data : []
  } catch (error) {
    errorMessage.value = getErrorMessage(error, '课程加载失败，请检查后端服务和登录状态')
  } finally {
    loading.value = false
  }
}

const openCourse = (course) => {
  if (!course?.id) {
    ElMessage.warning('课程缺少有效编号，暂时无法进入')
    return
  }
  router.push(`/teacher/course/${course.id}/workspace`)
}

const confirmDelete = async (course) => {
  if (!course?.id || deletingId.value) return
  try {
    await ElMessageBox.confirm(
      `确定删除「${course.name || '未命名课程'}」吗？删除后课程会从教师和学生的课程列表移出，历史作业、提交与成绩仍保留在系统中，界面暂不提供恢复入口。`,
      '删除课程',
      { type: 'warning', confirmButtonText: '删除课程', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return // 用户取消或关闭弹窗，不视为错误
  }
  deletingId.value = course.id
  try {
    await deleteCourse(course.id)
    ElMessage.success('课程已删除')
    await loadCourses()
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '课程删除失败，请稍后重试'))
  } finally {
    deletingId.value = null
  }
}

const releaseCropUrl = () => {
  cropImageUrl.value = ''
  if (pendingCoverUrl.value) {
    URL.revokeObjectURL(pendingCoverUrl.value)
    pendingCoverUrl.value = ''
  }
}

const openCreateDialog = () => {
  // 每次打开都按当前日期重算，跨学期/跨年后默认学期会自动更新
  const options = termOptions()
  terms.value = options
  form.value = { name: '', term: options[0], grade: '', coverImage: '' }
  coverError.value = ''
  cropVisible.value = false
  releaseCropUrl()
  coverUploadRef.value?.clearFiles()
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

const resetForm = () => {
  form.value = emptyForm()
  coverError.value = ''
  cropVisible.value = false
  releaseCropUrl()
  coverUploadRef.value?.clearFiles()
  formRef.value?.clearValidate()
}

const handleCoverChange = (uploadFile) => {
  coverError.value = ''
  // 清空 el-upload 内部列表，允许再次选择同一张图片
  coverUploadRef.value?.clearFiles()
  try {
    const file = assertSupportedCoverFile(uploadFile.raw)
    releaseCropUrl()
    pendingCoverUrl.value = URL.createObjectURL(file)
    cropImageUrl.value = pendingCoverUrl.value
    cropVisible.value = true
  } catch (error) {
    coverError.value = error?.message || '图片处理失败，请更换图片'
  }
}

const onCropConfirm = (dataUrl) => {
  form.value.coverImage = dataUrl
  coverError.value = ''
  cropVisible.value = false
}

const onCropError = (message) => {
  coverError.value = message || '图片处理失败，请更换图片'
}

const onCropClosed = () => releaseCropUrl()

const removeCover = () => {
  form.value.coverImage = ''
  coverError.value = ''
  coverUploadRef.value?.clearFiles()
}

const submitCourse = async () => {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const result = await createCourse({
      name: form.value.name,
      term: form.value.term,
      grade: form.value.grade || null,
      coverImage: form.value.coverImage || null
    })
    ElMessage.success(result?.code ? `课程创建成功，课程代码：${result.code}` : '课程创建成功')
    dialogVisible.value = false
    await loadCourses()
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '课程创建失败，请稍后重试'))
  } finally {
    submitting.value = false
  }
}

onMounted(loadCourses)
</script>

<style scoped>
.course-center-page { max-width: 1240px; margin: 0 auto; }
.course-center-header { display: flex; align-items: flex-end; justify-content: space-between; gap: 24px; margin-bottom: 28px; }
.course-center-header__actions { display: flex; gap: 10px; }
.eyebrow { margin: 0 0 8px; color: #2a86e2; font-size: 11px; font-weight: 700; letter-spacing: .16em; }
.course-center-header h1 { margin: 0; color: #263b53; font-size: 28px; }
.course-center-header p:last-child { margin: 8px 0 0; color: #8492a4; font-size: 14px; }
.course-alert { margin-bottom: 18px; }
.course-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(270px, 1fr)); gap: 22px; }
.course-card-wrap { position: relative; transition: transform .2s ease; }
.course-card-wrap:hover { transform: translateY(-4px); }
.course-card { width: 100%; height: 100%; overflow: hidden; padding: 0; border: 0; border-radius: 8px; color: #334155; background: #fff; box-shadow: 0 3px 12px rgba(34, 74, 112, .1); text-align: left; cursor: pointer; transition: box-shadow .2s ease; }
.course-card-wrap .course-card__delete.el-button { position: absolute; top: 10px; right: 10px; z-index: 2; width: 26px; height: 26px; min-height: 26px; padding: 0; border: 1px solid rgba(255,255,255,.85); background: rgba(255,255,255,.92); color: #8a97a7; box-shadow: 0 1px 6px rgba(20,50,90,.14); opacity: 0; transform: scale(.85); pointer-events: none; transition: opacity .18s ease, transform .18s ease, color .18s ease, background .18s ease; }
.course-card-wrap .course-card__delete.el-button .el-icon { font-size: 13px; }
.course-card-wrap:hover .course-card__delete.el-button, .course-card-wrap:focus-within .course-card__delete.el-button, .course-card-wrap .course-card__delete.el-button.is-deleting { opacity: 1; transform: none; pointer-events: auto; }
.course-card-wrap .course-card__delete.el-button:hover, .course-card-wrap .course-card__delete.el-button:focus { background: #fff; color: #e05252; }
@media (hover: none) { .course-card-wrap .course-card__delete.el-button { opacity: 1; transform: none; pointer-events: auto; } }
.course-card-wrap:hover .course-card { box-shadow: 0 8px 22px rgba(34, 74, 112, .16); }
.course-card__body { display: grid; gap: 9px; padding: 17px 18px 18px; }
.course-card__code { color: #2a86e2; font-size: 11px; font-weight: 700; letter-spacing: .08em; }
.course-card h2 { margin: 0; color: #263b53; font-size: 18px; }
.course-card__meta { display: flex; gap: 18px; color: #8a97a7; font-size: 12px; }
.course-card__action { display: flex; align-items: center; gap: 4px; margin-top: 6px; color: #2a86e2; font-size: 13px; font-weight: 600; }
@media (max-width: 640px) { .course-center-header { display: block; } .course-center-header .el-button { margin-top: 16px; } }
.term-select { width: 100%; }
.code-hint { width: 100%; padding: 9px 12px; border: 1px dashed #cbdced; border-radius: 8px; color: #6b8099; background: #f6faff; font-size: 12px; line-height: 1.6; }
.cover-editor { display: grid; gap: 10px; width: 100%; }
.cover-preview { width: 100%; height: 132px; overflow: hidden; border: 1px solid #dce8f5; border-radius: 8px; background: #f6faff; }
.cover-preview img { display: block; width: 100%; height: 100%; object-fit: cover; }
.cover-actions { display: flex; align-items: center; gap: 10px; }
.cover-tip { color: #8492a4; font-size: 12px; line-height: 1.6; }
.cover-error { color: #d9534f; font-size: 12px; }
@media (max-width: 520px) { .course-center-header__actions { margin-top: 16px; } }
</style>

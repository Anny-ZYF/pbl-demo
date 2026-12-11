<template>
  <nav class="teacher-navigation" aria-label="教师端导航">
    <RouterLink class="teacher-navigation__item" :to="workspacePath">
      <el-icon><House /></el-icon>
      <span>教师工作台</span>
    </RouterLink>
    <RouterLink v-if="route.params.courseId" class="teacher-navigation__item" :to="`/teacher/course/${route.params.courseId}/assignments`">
      <el-icon><Tickets /></el-icon>
      <span>作业管理</span>
    </RouterLink>
    <RouterLink v-if="route.params.courseId" class="teacher-navigation__item" :to="`/teacher/course/${route.params.courseId}/students`">
      <el-icon><User /></el-icon>
      <span>学生管理</span>
    </RouterLink>
    <RouterLink v-if="route.params.courseId" class="teacher-navigation__item" :to="`/teacher/course/${route.params.courseId}/scores`">
      <el-icon><DataAnalysis /></el-icon>
      <span>成绩查看</span>
    </RouterLink>
  </nav>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { ElIcon } from 'element-plus'
import { DataAnalysis, House, Tickets, User } from '@element-plus/icons-vue'

const route = useRoute()
const workspacePath = computed(() => route.params.courseId ? `/teacher/course/${route.params.courseId}/workspace` : '/teacher/courses')
</script>

<style scoped>
.teacher-navigation{display:grid;gap:7px;padding:18px 13px}
.teacher-navigation__item{display:flex;width:100%;height:46px;align-items:center;gap:12px;padding:0 14px;border:0;border-radius:10px;color:#64748b;background:transparent;text-decoration:none;transition:background .2s,color .2s,transform .2s}
.teacher-navigation__item:hover{color:#2563eb;background:#f1f6ff;transform:translateX(2px)}
.teacher-navigation__item.router-link-active{color:#2563eb;background:#eaf2ff;font-weight:600}
.teacher-navigation__item span{flex:1}
.teacher-navigation__item .el-icon{font-size:18px}
</style>

<template>
  <main class="login-page">
    <header class="login-topbar">
      <div class="login-topbar__brand">
        <img :src="logoImage" alt="WiseCollab" />
      </div>
      <span class="login-topbar__motto">协同 · 探索 · 共创</span>
    </header>

    <div class="login-layout">
      <section class="login-intro" aria-labelledby="system-title">
        <div class="login-intro__copy">
          <h1 id="system-title">WiseCollab</h1>
          <h2>连接知识与协作，驱动教学新可能</h2>
          <p class="login-description">以 PBL 为核心，打造融合教学、协作与智能的创新学习平台</p>
          <ul class="login-features" aria-label="平台能力">
            <li><span class="login-feature__icon"><img :src="featurePbl" alt="" /></span><span><strong>PBL 教学</strong><small>项目驱动学习</small></span></li>
            <li><span class="login-feature__icon"><img :src="featureTeam" alt="" /></span><span><strong>协同共创</strong><small>高效团队协作</small></span></li>
            <li><span class="login-feature__icon"><img :src="featureResource" alt="" /></span><span><strong>资源共享</strong><small>海量教学资源</small></span></li>
            <li><span class="login-feature__icon"><img :src="featureAi" alt="" /></span><span><strong>智能助手</strong><small>AI 助力教学</small></span></li>
          </ul>
        </div>
        <img :src="heroImage" alt="未来科技教育平台" class="login-hero" />
        <p class="login-slogan">让每一次学习，<br />都更有意义</p>
      </section>

      <section class="login-panel">
        <div class="login-card">
          <div class="login-card__heading">
            <h2>欢迎来到 WiseCollab</h2>
            <p>开启您的智慧教学之旅</p>
          </div>

          <el-alert
            v-if="route.query.reason === 'expired'"
            title="登录状态已失效，请重新登录"
            type="warning"
            :closable="false"
            show-icon
            class="login-alert"
          />
          <el-alert
            v-else-if="route.query.reason === 'password-changed'"
            title="密码修改成功，请使用新密码重新登录"
            type="success"
            :closable="false"
            show-icon
            class="login-alert"
          />

          <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
            <el-form-item prop="username">
              <el-input
                v-model.trim="form.username"
                size="large"
                placeholder="请输入账号"
                autocomplete="username"
                :prefix-icon="User"
                @keyup.enter="submit"
              />
            </el-form-item>
            <el-form-item prop="password">
              <el-input
                v-model="form.password"
                size="large"
                type="password"
                placeholder="请输入密码"
                autocomplete="current-password"
                show-password
                :prefix-icon="Lock"
                @keyup.enter="submit"
              />
            </el-form-item>
            <el-button class="login-button" type="primary" size="large" native-type="submit" :loading="submitting">
              登录
            </el-button>
          </el-form>

          <p class="login-help">如无法登录，请联系学校系统管理员。</p>
        </div>
      </section>
    </div>
  </main>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElAlert, ElButton, ElForm, ElFormItem, ElInput, ElMessage } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import heroImage from '@/assets/wise-collab-hero.png'
import logoImage from '@/assets/wise-collab-logo.png'
import featurePbl from '@/assets/login/feature-pbl.png'
import featureTeam from '@/assets/login/feature-team.png'
import featureResource from '@/assets/login/feature-resource.png'
import featureAi from '@/assets/login/feature-ai.png'
import '@/assets/fonts/ma-shan-zheng-slogan.css'
import { useAuthStore } from '@/stores/auth'
import { getErrorMessage } from '@/api/response'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const formRef = ref()
const submitting = ref(false)
const form = reactive({ username: '', password: '' })
const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid || submitting.value) return

  submitting.value = true
  try {
    const homePath = await authStore.login({
      username: form.username,
      password: form.password
    })
    const redirect = typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/')
      ? route.query.redirect
      : homePath
    await router.replace(redirect)
  } catch (error) {
    ElMessage.error(getErrorMessage(error, '登录失败，请检查账号和密码'))
  } finally {
    submitting.value = false
  }
}
</script>

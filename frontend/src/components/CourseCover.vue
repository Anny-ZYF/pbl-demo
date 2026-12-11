<template>
  <div class="course-cover-frame" :class="`course-cover-frame--${tone}`">
    <img
      v-if="showImage"
      :src="course.coverImage"
      :alt="`${name}封面`"
      @error="failed = true"
    />
    <span v-else class="course-cover-frame__name">{{ name }}</span>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { isValidCoverDataUrl } from '@/utils/courseCover'

const props = defineProps({
  course: { type: Object, required: true }
})

const failed = ref(false)
watch(() => props.course?.coverImage, () => { failed.value = false })

const name = computed(() => props.course?.name || '未命名课程')
const tone = computed(() => Number(props.course?.id || 0) % 4)
const showImage = computed(() => isValidCoverDataUrl(props.course?.coverImage) && !failed.value)
</script>

<style scoped>
/* 教师端、学生端课程卡片共用：与裁剪输出 960x480 一致，避免两端比例不同或二次裁切。 */
.course-cover-frame {
  position: relative;
  display: grid;
  width: 100%;
  aspect-ratio: 2 / 1;
  overflow: hidden;
  place-items: center;
  container-type: inline-size;
  color: #fff;
  background: linear-gradient(135deg, #2a86e2, #62b0ef);
}
.course-cover-frame--1 { background: linear-gradient(135deg, #6b59cf, #9a87e7); }
.course-cover-frame--2 { background: linear-gradient(135deg, #238e86, #5bc4b1); }
.course-cover-frame--3 { background: linear-gradient(135deg, #d37847, #efa271); }
.course-cover-frame img { display: block; width: 100%; height: 100%; object-fit: cover; }
.course-cover-frame__name {
  display: -webkit-box;
  max-width: 100%;
  overflow: hidden;
  padding: 0 6%;
  font-size: 15px;
  font-size: clamp(12px, 5cqw, 20px);
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: 0.02em;
  text-align: center;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
</style>

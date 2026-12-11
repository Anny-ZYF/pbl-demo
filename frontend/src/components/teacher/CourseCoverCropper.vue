<template>
  <el-dialog
    :model-value="modelValue"
    title="裁剪课程封面"
    width="min(560px, 92vw)"
    align-center
    :close-on-click-modal="false"
    @update:model-value="onVisibleChange"
    @closed="onClosed"
  >
    <div
      ref="stageRef"
      class="crop-stage"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointercancel="onPointerUp"
    >
      <img
        v-if="imageUrl"
        ref="imgRef"
        :src="imageUrl"
        :style="imageStyle"
        alt="待裁剪的课程图片"
        draggable="false"
        @load="measure"
      />
      <div v-if="ready" class="crop-box" :style="boxStyle" @pointerdown="onPointerDown">
        <span class="crop-box__grid" aria-hidden="true"></span>
      </div>
    </div>

    <div class="crop-controls">
      <span class="crop-controls__label">选区大小</span>
      <el-slider v-model="zoom" :min="20" :max="100" :show-tooltip="false" :disabled="!ready" @input="applyZoom" />
      <span class="crop-controls__value">{{ zoom }}%</span>
      <p class="crop-hint">
        拖动白色选区调整位置，滑块调整大小；裁剪比例固定 2:1（与课程卡片一致），确认后统一输出 {{ COVER_OUTPUT_WIDTH }}×{{ COVER_OUTPUT_HEIGHT }}。
      </p>
    </div>

    <template #footer>
      <el-button :disabled="!ready" @click="useOriginal">使用完整图片</el-button>
      <el-button @click="close">取消</el-button>
      <el-button type="primary" :disabled="!ready" @click="applyCrop">应用裁剪</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { ElButton, ElDialog, ElSlider } from 'element-plus'
import {
  COVER_OUTPUT_HEIGHT,
  COVER_OUTPUT_WIDTH,
  COVER_RATIO,
  compressCoverImage,
  coverCropRect,
  cropCoverImage
} from '@/utils/courseCover'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  imageUrl: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue', 'confirm', 'error', 'closed'])

const stageRef = ref(null)
const imgRef = ref(null)
const natural = ref({ width: 0, height: 0 })
const stage = ref({ width: 0, height: 0 })
const box = ref({ left: 0, top: 0, width: 0 })
const zoom = ref(80)
const drag = ref(null)

const display = computed(() => {
  const { width: naturalWidth, height: naturalHeight } = natural.value
  const { width: stageWidth, height: stageHeight } = stage.value
  if (!naturalWidth || !naturalHeight || !stageWidth || !stageHeight) {
    return { width: 0, height: 0, offsetX: 0, offsetY: 0 }
  }
  const scale = Math.min(stageWidth / naturalWidth, stageHeight / naturalHeight)
  const width = naturalWidth * scale
  const height = naturalHeight * scale
  return { width, height, offsetX: (stageWidth - width) / 2, offsetY: (stageHeight - height) / 2 }
})
const boxHeight = computed(() => box.value.width / COVER_RATIO)
const ready = computed(() => display.value.width > 0 && box.value.width > 0)
const imageStyle = computed(() => ({
  left: `${display.value.offsetX}px`,
  top: `${display.value.offsetY}px`,
  width: `${display.value.width}px`,
  height: `${display.value.height}px`
}))
const boxStyle = computed(() => ({
  left: `${box.value.left}px`,
  top: `${box.value.top}px`,
  width: `${box.value.width}px`,
  height: `${boxHeight.value}px`
}))

const clampBox = (left, top, width) => {
  const area = display.value
  const clampedWidth = Math.max(20, Math.min(width, area.width, area.height * COVER_RATIO))
  const height = clampedWidth / COVER_RATIO
  return {
    left: Math.max(area.offsetX, Math.min(left, area.offsetX + area.width - clampedWidth)),
    top: Math.max(area.offsetY, Math.min(top, area.offsetY + area.height - height)),
    width: clampedWidth
  }
}

const initBox = () => {
  const area = display.value
  if (!area.width) return
  const width = Math.min(area.width * 0.8, area.height * COVER_RATIO * 0.9)
  box.value = clampBox(
    area.offsetX + (area.width - width) / 2,
    area.offsetY + (area.height - width / COVER_RATIO) / 2,
    width
  )
  zoom.value = Math.round((box.value.width / area.width) * 100)
}

const measure = () => {
  const element = stageRef.value
  const image = imgRef.value
  if (!element || !image?.complete || !image.naturalWidth) return
  stage.value = { width: element.clientWidth, height: element.clientHeight }
  natural.value = { width: image.naturalWidth, height: image.naturalHeight }
  initBox()
}

watch(() => props.modelValue, async (open) => {
  if (open) {
    await nextTick()
    measure()
  }
})

const onClosed = () => {
  natural.value = { width: 0, height: 0 }
  box.value = { left: 0, top: 0, width: 0 }
  drag.value = null
  emit('closed')
}
const onVisibleChange = (value) => emit('update:modelValue', value)
const close = () => emit('update:modelValue', false)

const applyZoom = () => {
  if (!ready.value) return
  const centerX = box.value.left + box.value.width / 2
  const centerY = box.value.top + boxHeight.value / 2
  const width = (display.value.width * zoom.value) / 100
  box.value = clampBox(centerX - width / 2, centerY - (width / COVER_RATIO) / 2, width)
}

const onPointerDown = (event) => {
  if (!ready.value) return
  event.preventDefault()
  drag.value = { x: event.clientX, y: event.clientY, left: box.value.left, top: box.value.top }
  event.currentTarget.setPointerCapture?.(event.pointerId)
}
const onPointerMove = (event) => {
  if (!drag.value) return
  box.value = clampBox(
    drag.value.left + event.clientX - drag.value.x,
    drag.value.top + event.clientY - drag.value.y,
    box.value.width
  )
}
const onPointerUp = () => { drag.value = null }

const report = (action) => {
  try {
    const image = imgRef.value
    if (!image?.naturalWidth) throw new Error('图片尚未加载完成，请重新选择')
    emit('confirm', action(image))
    close()
  } catch (error) {
    emit('error', error?.message || '图片处理失败，请更换图片')
  }
}
const applyCrop = () => report((image) =>
  cropCoverImage(image, coverCropRect(natural.value, display.value, box.value)))
const useOriginal = () => report((image) => compressCoverImage(image))
</script>

<style scoped>
.crop-stage { position: relative; width: 100%; height: min(300px, 42vh); overflow: hidden; border-radius: 8px; background: #1f2937; touch-action: none; }
.crop-stage img { position: absolute; user-select: none; }
.crop-box { position: absolute; border: 2px solid #fff; box-shadow: 0 0 0 9999px rgba(15,23,42,.55); cursor: move; touch-action: none; }
.crop-box__grid { position: absolute; inset: 0; pointer-events: none; background: linear-gradient(to right, transparent calc(50% - .5px), rgba(255,255,255,.4) 50%, transparent calc(50% + .5px)), linear-gradient(to bottom, transparent calc(50% - .5px), rgba(255,255,255,.4) 50%, transparent calc(50% + .5px)); }
.crop-controls { display: grid; grid-template-columns: auto 1fr auto; gap: 12px; align-items: center; margin-top: 14px; }
.crop-controls__label { color: #526982; font-size: 13px; white-space: nowrap; }
.crop-controls__value { color: #8492a4; font-size: 12px; }
.crop-hint { grid-column: 1 / -1; margin: 0; color: #8492a4; font-size: 12px; line-height: 1.6; }
@media (max-width: 520px) { .crop-stage { height: min(240px, 36vh); } }
</style>

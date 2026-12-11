// 课程封面在浏览器里先裁剪/压缩成受控长度的 data URL，再随「新建课程」JSON 一起提交。
// 后端 com.gdmu.teaching.CourseCover 会用同样的类型白名单与长度上限复核。
export const COVER_MAX_LENGTH = 400000
export const COVER_MAX_SOURCE_BYTES = 8 * 1024 * 1024
export const COVER_TYPES = ['image/jpeg', 'image/png', 'image/webp']
/** 与课程卡片封面接近的宽高比，裁剪后不会再被 object-fit: cover 二次裁切。 */
export const COVER_RATIO = 2 / 1
export const COVER_OUTPUT_WIDTH = 960
export const COVER_OUTPUT_HEIGHT = 480
const COVER_MAX_EDGE = 960
const QUALITY_STEPS = [0.82, 0.7, 0.58, 0.45, 0.35]

export function assertSupportedCoverFile(file) {
  if (!file) throw new Error('请选择图片文件')
  if (!COVER_TYPES.includes(file.type)) throw new Error('课程封面仅支持 JPG、PNG、WebP 图片')
  if (file.size > COVER_MAX_SOURCE_BYTES) throw new Error('图片不能超过 8MB，请更换图片')
  return file
}

export function isValidCoverDataUrl(value) {
  if (typeof value !== 'string' || value.length > COVER_MAX_LENGTH) return false
  return /^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/]+={0,2}$/.test(value)
}

const loadImage = (file) => new Promise((resolve, reject) => {
  const url = URL.createObjectURL(file)
  const image = new Image()
  image.onload = () => {
    URL.revokeObjectURL(url)
    resolve(image)
  }
  image.onerror = () => {
    URL.revokeObjectURL(url)
    reject(new Error('图片无法读取，请更换图片'))
  }
  image.src = url
})

const canvasContext = (width, height) => {
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  const context = canvas.getContext('2d')
  if (!context) throw new Error('当前浏览器不支持图片处理')
  // PNG/WebP 的透明区域转成 JPEG 时先铺白底，避免出现黑块。
  context.fillStyle = '#ffffff'
  context.fillRect(0, 0, width, height)
  return { canvas, context }
}

const drawToDataUrl = (image, edge, quality) => {
  const scale = Math.min(1, edge / Math.max(image.naturalWidth, image.naturalHeight))
  const width = Math.max(1, Math.round(image.naturalWidth * scale))
  const height = Math.max(1, Math.round(image.naturalHeight * scale))
  const { canvas, context } = canvasContext(width, height)
  context.drawImage(image, 0, 0, width, height)
  return canvas.toDataURL('image/jpeg', quality)
}

/** 逐级降低 JPEG 质量，保证最终字符串不超过后端上限。strict=false 时返回 null 供调用方降级分辨率。 */
export function fitCoverLength(render, { strict = true } = {}) {
  for (const quality of QUALITY_STEPS) {
    const dataUrl = render(quality)
    if (dataUrl.length <= COVER_MAX_LENGTH) return dataUrl
  }
  if (strict) throw new Error('图片压缩后仍然过大，请更换更小的图片')
  return null
}

/** 整张图等比压缩（用户选择「使用完整图片」时走这条路径）。 */
export function compressCoverImage(image) {
  let edge = COVER_MAX_EDGE
  // 先降质量，再降分辨率，保证最终字符串一定不超过后端上限。
  for (let round = 0; round < 3; round += 1) {
    const result = fitCoverLength((quality) => drawToDataUrl(image, edge, quality), { strict: false })
    if (result) return result
    edge = Math.round(edge * 0.72)
  }
  throw new Error('图片压缩后仍然过大，请更换更小的图片')
}

export async function compressCourseCover(file) {
  assertSupportedCoverFile(file)
  return compressCoverImage(await loadImage(file))
}

/**
 * 把裁剪舞台坐标换算成原图坐标，供 canvas.drawImage 使用。
 * natural/display 为 {width,height}，display 另有 offsetX/offsetY；box 为 {left,top,width}。
 * 选区高度由固定比例 COVER_RATIO 决定，所有值都夹在原图范围内。
 */
export function coverCropRect(natural, display, box) {
  if (!natural.width || !display.width) throw new Error('图片尚未加载完成')
  const scale = natural.width / display.width
  const sx = Math.max(0, Math.min((box.left - display.offsetX) * scale, natural.width - 1))
  const sy = Math.max(0, Math.min((box.top - display.offsetY) * scale, natural.height - 1))
  // 宽高同时受图片边界约束，且始终保持固定比例，避免裁剪结果被拉伸。
  const sw = Math.max(1, Math.min(box.width * scale, natural.width - sx,
    (natural.height - sy) * COVER_RATIO))
  const sh = Math.max(1, sw / COVER_RATIO)
  return { sx, sy, sw, sh }
}

/** 按选区绘制成统一尺寸的封面，输出仍是后端接受的 jpeg data URL。 */
export function cropCoverImage(image, rect) {
  const { canvas, context } = canvasContext(COVER_OUTPUT_WIDTH, COVER_OUTPUT_HEIGHT)
  context.drawImage(image, rect.sx, rect.sy, rect.sw, rect.sh,
    0, 0, COVER_OUTPUT_WIDTH, COVER_OUTPUT_HEIGHT)
  return fitCoverLength((quality) => canvas.toDataURL('image/jpeg', quality))
}

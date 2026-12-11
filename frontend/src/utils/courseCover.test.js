import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  COVER_MAX_LENGTH,
  COVER_MAX_SOURCE_BYTES,
  COVER_OUTPUT_HEIGHT,
  COVER_OUTPUT_WIDTH,
  COVER_RATIO,
  assertSupportedCoverFile,
  compressCourseCover,
  coverCropRect,
  cropCoverImage,
  fitCoverLength,
  isValidCoverDataUrl
} from './courseCover'

const jpegUrl = 'data:image/jpeg;base64,/9j/4AAQSkZJRg=='
const pngUrl = 'data:image/png;base64,iVBORw0KGgoAAA='

describe('cover ratio', () => {
  it('keeps the crop ratio and output dimensions consistent with the shared card', () => {
    expect(COVER_RATIO).toBe(2)
    expect(COVER_OUTPUT_WIDTH / COVER_OUTPUT_HEIGHT).toBeCloseTo(COVER_RATIO)
  })
})

describe('assertSupportedCoverFile', () => {
  it('accepts jpeg, png and webp', () => {
    for (const type of ['image/jpeg', 'image/png', 'image/webp']) {
      expect(assertSupportedCoverFile({ type, size: 1024 }).type).toBe(type)
    }
  })

  it('rejects unsupported types, missing files and oversized sources', () => {
    expect(() => assertSupportedCoverFile(null)).toThrow('请选择图片文件')
    expect(() => assertSupportedCoverFile({ type: 'image/gif', size: 10 })).toThrow('JPG、PNG、WebP')
    expect(() => assertSupportedCoverFile({ type: 'image/svg+xml', size: 10 })).toThrow('JPG、PNG、WebP')
    expect(() => assertSupportedCoverFile({ type: 'image/png', size: COVER_MAX_SOURCE_BYTES + 1 })).toThrow('8MB')
  })
})

describe('isValidCoverDataUrl', () => {
  it('accepts supported image data urls', () => {
    expect(isValidCoverDataUrl(jpegUrl)).toBe(true)
    expect(isValidCoverDataUrl(pngUrl)).toBe(true)
    expect(isValidCoverDataUrl('data:image/webp;base64,UklGRg==')).toBe(true)
  })

  it('rejects non-image, malformed and oversized values', () => {
    expect(isValidCoverDataUrl(null)).toBe(false)
    expect(isValidCoverDataUrl('')).toBe(false)
    expect(isValidCoverDataUrl('data:image/svg+xml;base64,PHN2Zz4=')).toBe(false)
    expect(isValidCoverDataUrl('/api/v1/files?key=cover.png')).toBe(false)
    expect(isValidCoverDataUrl('data:image/jpeg;base64,')).toBe(false)
    expect(isValidCoverDataUrl('data:image/jpeg;base64,@@@@')).toBe(false)
    expect(isValidCoverDataUrl(`data:image/jpeg;base64,${'A'.repeat(COVER_MAX_LENGTH)}`)).toBe(false)
  })
})

describe('compressCourseCover', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  const stubBrowser = (dataUrl) => {
    const canvas = {
      width: 0,
      height: 0,
      getContext: () => ({ fillStyle: '', fillRect: () => {}, drawImage: () => {} }),
      toDataURL: vi.fn(() => dataUrl)
    }
    vi.stubGlobal('URL', { createObjectURL: () => 'blob:fake', revokeObjectURL: () => {} })
    vi.stubGlobal('Image', class {
      set src(value) {
        this.naturalWidth = 1600
        this.naturalHeight = 900
        this.onload?.()
      }
    })
    vi.stubGlobal('document', { createElement: () => canvas })
    return canvas
  }

  it('scales down and returns a jpeg data url', async () => {
    const canvas = stubBrowser(jpegUrl)
    const result = await compressCourseCover({ type: 'image/png', size: 2048 })

    expect(result).toBe(jpegUrl)
    expect(canvas.width).toBe(960)
    expect(canvas.height).toBe(540)
    expect(canvas.toDataURL).toHaveBeenCalledWith('image/jpeg', 0.82)
  })

  it('gives up with a clear error when the image stays too large', async () => {
    stubBrowser(`data:image/jpeg;base64,${'A'.repeat(COVER_MAX_LENGTH)}`)

    await expect(compressCourseCover({ type: 'image/jpeg', size: 2048 }))
      .rejects.toThrow('压缩后仍然过大')
  })
})

describe('fitCoverLength', () => {
  it('returns the first data url that fits the backend limit', () => {
    const render = vi.fn((quality) => `data:image/jpeg;base64,${'A'.repeat(quality > 0.7 ? COVER_MAX_LENGTH : 20)}`)
    expect(fitCoverLength(render)).toContain('A'.repeat(20))
    expect(render).toHaveBeenCalledTimes(2)
  })

  it('throws by default and returns null when not strict', () => {
    const tooBig = () => 'A'.repeat(COVER_MAX_LENGTH + 1)
    expect(() => fitCoverLength(tooBig)).toThrow('压缩后仍然过大')
    expect(fitCoverLength(tooBig, { strict: false })).toBeNull()
  })
})

describe('coverCropRect', () => {
  const natural = { width: 1600, height: 900 }
  const display = { width: 800, height: 450, offsetX: 10, offsetY: 20 }

  it('maps a stage box back into source pixels with the fixed ratio', () => {
    const rect = coverCropRect(natural, display, { left: 210, top: 120, width: 400 })
    expect(rect.sx).toBe(400)
    expect(rect.sy).toBe(200)
    expect(rect.sw).toBe(800)
    expect(rect.sh).toBeCloseTo(800 / COVER_RATIO)
  })

  it('clamps out-of-range boxes inside the source image', () => {
    const rect = coverCropRect(natural, display, { left: -500, top: -500, width: 5000 })
    expect(rect.sx).toBe(0)
    expect(rect.sy).toBe(0)
    expect(rect.sw).toBe(1600)
    expect(rect.sh).toBeCloseTo(1600 / COVER_RATIO)
  })

  it('rejects an image that has not loaded', () => {
    expect(() => coverCropRect(natural, { ...display, width: 0 }, { left: 0, top: 0, width: 10 }))
      .toThrow('图片尚未加载完成')
  })
})

describe('cropCoverImage', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('draws the selected rectangle into a fixed size canvas', () => {
    const calls = []
    vi.stubGlobal('document', {
      createElement: () => ({
        width: 0,
        height: 0,
        getContext: () => ({ fillStyle: '', fillRect: () => {}, drawImage: (...args) => calls.push(args) }),
        toDataURL: vi.fn(() => jpegUrl)
      })
    })
    const image = { naturalWidth: 1600, naturalHeight: 900 }
    const rect = { sx: 10, sy: 20, sw: 800, sh: 800 / COVER_RATIO }

    expect(cropCoverImage(image, rect)).toBe(jpegUrl)
    expect(calls[0]).toEqual([image, 10, 20, 800, 800 / COVER_RATIO,
      0, 0, COVER_OUTPUT_WIDTH, COVER_OUTPUT_HEIGHT])
  })
})

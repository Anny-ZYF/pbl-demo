import { describe, expect, it } from 'vitest'
import { currentTerm, termOptions } from './term'

describe('currentTerm', () => {
  it('12 月属于当年学年的第一学期', () => {
    expect(currentTerm(new Date(2026, 11, 11))).toBe('2026-2027第一学期')
  })

  it('次年 1 月仍属于上一学年第一学期', () => {
    expect(currentTerm(new Date(2027, 0, 15))).toBe('2026-2027第一学期')
  })

  it('3 月属于上一学年第二学期', () => {
    expect(currentTerm(new Date(2027, 2, 10))).toBe('2026-2027第二学期')
  })

  it('8 月进入新学年第一学期', () => {
    expect(currentTerm(new Date(2027, 7, 1))).toBe('2027-2028第一学期')
  })
})

describe('termOptions', () => {
  it('第一项为当前学期，之后按时间倒序排列', () => {
    const options = termOptions(new Date(2026, 11, 11), 6)
    expect(options).toEqual([
      '2026-2027第一学期',
      '2025-2026第二学期',
      '2025-2026第一学期',
      '2024-2025第二学期',
      '2024-2025第一学期',
      '2023-2024第二学期'
    ])
  })

  it('第二学期为当前时，往前接着上一学年第一学期', () => {
    const options = termOptions(new Date(2027, 2, 10), 3)
    expect(options).toEqual([
      '2026-2027第二学期',
      '2026-2027第一学期',
      '2025-2026第二学期'
    ])
  })

  it('下拉中不出现尚未到来的学期', () => {
    const options = termOptions(new Date(2026, 11, 11), 4)
    expect(options[0]).toBe('2026-2027第一学期')
    expect(options).not.toContain('2026-2027第二学期')
  })

  it('默认生成 12 个学期且无重复', () => {
    const options = termOptions(new Date(2026, 11, 11))
    expect(options).toHaveLength(12)
    expect(new Set(options).size).toBe(12)
  })
})

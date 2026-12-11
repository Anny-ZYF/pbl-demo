import { describe, expect, it } from 'vitest'
import {
  groupSubmissionStatus,
  isAutoLocked,
  isSubmissionOpen,
  workloadChecklistHint
} from './assignmentWindow'

const NOW = new Date('2026-11-19T10:00:00+08:00').getTime()

describe('isSubmissionOpen', () => {
  it('stays open from publication until the deadline, without a formation phase', () => {
    const detail = {
      publishedAt: '2026-11-19T09:00:00+08:00',
      deadline: '2026-11-21T23:59:00+08:00'
    }
    expect(isSubmissionOpen(detail, NOW)).toBe(true)
  })

  it('is open one minute after publication (old code would still be in the formation window)', () => {
    const published = new Date(NOW - 60_000).toISOString()
    const deadline = new Date(NOW + 3_600_000).toISOString()
    expect(isSubmissionOpen({ publishedAt: published, deadline }, NOW)).toBe(true)
  })

  it('closes at the deadline regardless of publishedAt', () => {
    expect(isSubmissionOpen({
      publishedAt: '2026-11-19T09:00:00+08:00',
      deadline: new Date(NOW - 1).toISOString()
    }, NOW)).toBe(false)
  })

  it('treats a missing deadline as closed', () => {
    expect(isSubmissionOpen({ publishedAt: new Date(NOW).toISOString() }, NOW)).toBe(false)
  })
})

describe('groupSubmissionStatus', () => {
  it('asks an ungrouped student to join a group while the window is open', () => {
    expect(groupSubmissionStatus({ submissionOpen: true, groupName: null }))
      .toEqual({ text: '待入组', tone: 'pending' })
  })

  it('allows submission immediately after joining a group', () => {
    expect(groupSubmissionStatus({ submissionOpen: true, groupName: '第3组' }))
      .toEqual({ text: '待提交', tone: 'pending' })
  })

  it('never reports a 组队中 state', () => {
    const states = [
      groupSubmissionStatus({ submissionOpen: true, groupName: null }),
      groupSubmissionStatus({ submissionOpen: true, groupName: '第3组' }),
      groupSubmissionStatus({ submissionOpen: false })
    ]
    expect(states.every((state) => state.text !== '组队中')).toBe(true)
  })

  it('keeps submitted / returned / reviewed precedence over the deadline', () => {
    expect(groupSubmissionStatus({ submitted: true, submissionOpen: false }).text).toBe('已提交')
    expect(groupSubmissionStatus({ returned: true, submitted: true, submissionOpen: true }).text).toBe('已退回·待重交')
    expect(groupSubmissionStatus({ reviewed: true, returned: true }).text).toBe('已批阅')
  })

  it('shows 已截止 after the deadline', () => {
    expect(groupSubmissionStatus({ submissionOpen: false }).text).toBe('已截止')
  })
})

describe('workloadChecklistHint', () => {
  it('distinguishes a deadline auto-lock from a normal saved version', () => {
    expect(workloadChecklistHint({ hasVersion: true, autoLocked: true, versionNo: 2 }))
      .toBe('截止自动锁定')
    expect(workloadChecklistHint({ hasVersion: true, autoLocked: false, versionNo: 2 }))
      .toBe('已保存（第 2 版）')
  })

  it('normalises MySQL boolean values', () => {
    expect(isAutoLocked(1)).toBe(true)
    expect(isAutoLocked(true)).toBe(true)
    expect(isAutoLocked(0)).toBe(false)
    expect(workloadChecklistHint({ hasVersion: true, autoLocked: 1, versionNo: 1 })).toBe('截止自动锁定')
  })

  it('keeps loading / not-filled / missing-version hints unchanged', () => {
    expect(workloadChecklistHint(null)).toBe('加载中')
    expect(workloadChecklistHint({ hasVersion: false })).toBe('尚未填写分工')
    expect(workloadChecklistHint({ hasVersion: true })).toBe('已保存（第 — 版）')
  })
})

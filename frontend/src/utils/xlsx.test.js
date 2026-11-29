import { describe, expect, it } from 'vitest'
import * as XLSX from 'xlsx'
import { buildSheet, dateStamp, safeFileName } from './xlsx'

describe('safeFileName', () => {
  it('replaces invalid filename characters and falls back on blank names', () => {
    expect(safeFileName('a/b:c*d?')).toBe('a_b_c_d_')
    expect(safeFileName('  ')).toBe('导出')
    expect(safeFileName(null, '作业成绩')).toBe('作业成绩')
  })
})

describe('dateStamp', () => {
  it('formats a date as YYYYMMDD', () => {
    expect(dateStamp(new Date(2026, 10, 29))).toBe('20261129')
    expect(dateStamp(new Date(2026, 0, 5))).toBe('20260105')
  })
})

describe('buildSheet', () => {
  it('puts headers on the first row and data rows after it', () => {
    const sheet = buildSheet(['姓名', '学号'], [['张三', '2024001'], ['李四', '2024002']])
    expect(sheet['!ref']).toBe('A1:B3')
    expect(sheet.A1.v).toBe('姓名')
    expect(sheet.B3.v).toBe('2024002')
  })

  it('keeps leading = + - @ values as plain text, not formulas', () => {
    const sheet = buildSheet(['x'], [['=1+1'], ['@SUM(A1)'], ['-abc'], ['+1']])
    for (const cell of ['A2', 'A3', 'A4', 'A5']) {
      expect(sheet[cell].t).toBe('s')
      expect(sheet[cell].f).toBeUndefined()
    }
  })

  it('can be written into a real xlsx workbook', () => {
    const workbook = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(workbook, buildSheet(['姓名'], [['张三']]), 'Sheet1')
    const bytes = XLSX.write(workbook, { bookType: 'xlsx', type: 'array' })
    expect(bytes.byteLength).toBeGreaterThan(0)
    const parsed = XLSX.read(bytes, { type: 'array' })
    expect(XLSX.utils.sheet_to_json(parsed.Sheets.Sheet1, { header: 1 }))
      .toEqual([['姓名'], ['张三']])
  })
})

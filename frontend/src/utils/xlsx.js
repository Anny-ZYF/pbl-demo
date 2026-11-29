// 表格导出统一入口：教师端导出的名单和成绩默认都是 .xlsx。
import * as XLSX from 'xlsx'

/** 文件名里去掉 Windows / macOS 都不接受的字符，空白名给一个兜底。 */
export const safeFileName = (name, fallback = '导出') => {
  const text = String(name ?? '').replace(/[\\/:*?"<>|]/g, '_').trim()
  return text || fallback
}

/** 导出文件名用的日期戳，如 20261128。 */
export const dateStamp = (date = new Date()) => {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}${pad(date.getMonth() + 1)}${pad(date.getDate())}`
}

/** 把表头与二维数据行构造成 SheetJS 工作表。数据字符串一律按文本写入。 */
export function buildSheet(headers, rows) {
  return XLSX.utils.aoa_to_sheet([headers, ...rows])
}

/**
 * 下载 .xlsx 文件。filename 应带 .xlsx 后缀（调用方负责）。
 * 用 array 类型 + 浏览器原生下载，避免 writeFile 在部分打包环境下的兼容问题。
 */
export function downloadXlsx(filename, headers, rows) {
  const workbook = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(workbook, buildSheet(headers, rows), 'Sheet1')
  const buffer = XLSX.write(workbook, { bookType: 'xlsx', type: 'array' })
  const blob = new Blob([buffer], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.append(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}

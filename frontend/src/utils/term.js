// 学期命名：<起始学年>-<起始学年+1><第一/第二学期>。
// 学年以 8 月为界：8–12 月与次年 1 月属同一学年的第一学期，2–7 月属该学年第二学期。
const HALF_NAMES = ['第一学期', '第二学期']

export function formatTerm(startYear, half) {
  return `${startYear}-${startYear + 1}${HALF_NAMES[half]}`
}

/** 当前日期所属学期，作为新建课程的默认值。 */
export function currentTerm(now = new Date()) {
  return termSequence(now, 1)[0]
}

/**
 * 从当前学期往前生成 count 个学期，第一项即默认学期。
 * 每次打开新建课程对话框时重新计算，跨年后默认值会自动更新。
 */
export function termOptions(now = new Date(), count = 12) {
  return termSequence(now, count)
}

function termSequence(now, count) {
  const year = now.getFullYear()
  const month = now.getMonth() + 1
  let startYear = month >= 8 ? year : year - 1
  let half = month >= 8 || month === 1 ? 0 : 1
  const terms = []
  for (let index = 0; index < count; index += 1) {
    terms.push(formatTerm(startYear, half))
    // 严格按时间往回走：第二学期往前是同年第一学期，第一学期往前是上一学年第二学期
    if (half === 1) {
      half = 0
    } else {
      half = 1
      startYear -= 1
    }
  }
  return terms
}

/**
 * 关闭 / 隐藏的功能菜单。
 *
 * 说明：
 *   菜单数据来自后端 sys_router（登录时写入 sessionStorage）。这里按 code / name / id
 *   匹配需要关闭的菜单，命中后连同其所有子菜单一起从顶栏、侧边栏和前端路由中移除。
 *   需要恢复显示时，把对应条目从下面的数组里删掉即可（无需改数据库）。
 *
 * 字段对应关系（sys_router）：code = 前端组件路径（如 screen/show），url = 页面路由（如 show），
 * name = 菜单名称（分组节点通常没有 url）。code 跨环境最稳定，优先用它匹配。
 */
const HIDDEN_MENU_CODES = [
  'outpatient/remoteDiagnosisTreatment', // 门诊 / 远程治疗管理
  'screen/show', // 系统管理 / 大屏展示
  'screen/showTo', // 系统管理 / 随访系统
  'screem/tudck', // 系统管理 / 随访系统（历史拼写）
  'tudck', // 系统管理 / 随访系统（历史写法）
]

const HIDDEN_MENU_NAMES = [
  '慢病随访', // 系统管理 / 慢病随访（分组节点，code 与 url 为空）
]

// 兜底：当前数据库中的菜单 id（换库后 id 会变，正常应命中上面的 code / name）
const HIDDEN_MENU_IDS = [
  '1819180196202150169', // 门诊 / 远程治疗管理
  '1334242001512479405', // 系统管理 / 大屏展示
  '1334242001512479407', // 系统管理 / 慢病随访
  '1684199097889120408', // 系统管理 / 随访系统
]

function normalize(value) {
  if (!value || typeof value !== 'string') return ''
  return value.trim().replace(/^\/+/, '').replace(/\/+$/, '')
}

function isHiddenMenu(router) {
  if (!router) return false

  const id = router.id === undefined || router.id === null ? '' : String(router.id)
  if (id && HIDDEN_MENU_IDS.indexOf(id) !== -1) return true
  if (router.name && HIDDEN_MENU_NAMES.indexOf(router.name) !== -1) return true

  return (
    HIDDEN_MENU_CODES.indexOf(normalize(router.code)) !== -1 ||
    HIDDEN_MENU_CODES.indexOf(normalize(router.url)) !== -1
  )
}

/**
 * 过滤被关闭的菜单及其子菜单。
 * @param {Array} routers 登录接口返回的路由数组
 * @returns {Array} 过滤后的路由数组
 */
export function filterHiddenMenus(routers) {
  if (!Array.isArray(routers) || routers.length === 0) return routers

  const hiddenIds = []
  routers.forEach((router) => {
    if (isHiddenMenu(router)) hiddenIds.push(String(router.id))
  })
  if (hiddenIds.length === 0) return routers

  // 递归标记：父节点被隐藏时，子节点一并隐藏（菜单层级可能有多层）
  let changed = true
  while (changed) {
    changed = false
    routers.forEach((router) => {
      const id = router.id === undefined || router.id === null ? '' : String(router.id)
      if (hiddenIds.indexOf(id) !== -1) return
      const parentId =
        router.parent && router.parent.id !== undefined && router.parent.id !== null
          ? String(router.parent.id)
          : ''
      if (parentId && hiddenIds.indexOf(parentId) !== -1) {
        hiddenIds.push(id)
        changed = true
      }
    })
  }

  return routers.filter((router) => {
    const id = router.id === undefined || router.id === null ? '' : String(router.id)
    return hiddenIds.indexOf(id) === -1
  })
}

export default {
  filterHiddenMenus,
}

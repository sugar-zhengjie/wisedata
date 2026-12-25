import { Link } from 'react-router-dom'
import type { MenuProps } from 'antd'
import type { AuthMenuNode } from '../../api/types'
import { iamMenuIcon } from './iamMenuIcons'

export function buildAntdMenuItems(nodes: AuthMenuNode[], depth = 0): MenuProps['items'] {
  return nodes.map((node) => {
    const children = node.children?.length ? buildAntdMenuItems(node.children, depth + 1) : undefined
    const isGroup = node.menuType === 'GROUP' && children?.length
    if (isGroup && depth === 0) {
      return {
        type: 'group' as const,
        label: node.title,
        children,
      }
    }
    if (isGroup && depth > 0) {
      const icon = iamMenuIcon(node.icon)
      return {
        key: node.menuCode || node.key,
        icon,
        label: node.title,
        children,
      }
    }
    const icon = iamMenuIcon(node.icon)
    const path = node.path
    const label = path ? <Link to={path}>{node.title}</Link> : node.title
    return {
      key: path || node.menuCode || node.key,
      icon,
      label,
      children,
    }
  })
}
import { useEffect, useMemo, useState } from 'react'
import { Alert, Button, Layout, Menu, Select, Space, theme, Typography, type MenuProps } from 'antd'
import {
  ApiOutlined,
  DatabaseOutlined,
  DeploymentUnitOutlined,
  FileTextOutlined,
  HomeOutlined,
  NodeIndexOutlined,
  ReadOutlined,
  RobotOutlined,
  TableOutlined,
  MessageOutlined,
  ApartmentOutlined,
  FolderOpenOutlined,
  AuditOutlined,
  CloudSyncOutlined,
  ShareAltOutlined,
  SyncOutlined,
  SafetyCertificateOutlined,
  BarChartOutlined,
  PieChartOutlined,
} from '@ant-design/icons'
import { Link, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { getProjectCode, setProjectCode, isProjectAllowed } from '../api/client'
import { authApi } from '../api'
import type { AuthMenuNode, PlatformProject, PlatformUser } from '../api/types'
import { BRAND } from '../brand'
import { workbenchStore, useWorkbenchActivity } from '../stores/workbenchStore'
import { WorkbenchVisibleProvider } from '../context/workbenchVisibility'
import WorkbenchPage from '../pages/WorkbenchPage'
import { buildAntdMenuItems } from './iam/buildAntdMenu'

const { Header, Sider, Content } = Layout

/** 从菜单树收集路由 key（以 / 开头） */
function collectMenuRouteKeys(items: MenuProps['items']): string[] {
  const routes: string[] = []
  const walk = (nodes: MenuProps['items']) => {
    for (const node of nodes ?? []) {
      if (!node || typeof node !== 'object') continue
      if ('key' in node) {
        const k = String(node.key)
        if (k.startsWith('/')) routes.push(k)
      }
      if ('children' in node && node.children) {
        walk(node.children as MenuProps['items'])
      }
    }
  }
  walk(items)
  return routes
}

const menuItems: MenuProps['items'] = [
  {
    type: 'group',
    label: '首页与问数',
    children: [
      { key: '/', icon: <HomeOutlined />, label: <Link to="/">首页</Link> },
      {
        key: BRAND.workbenchPath,
        icon: <MessageOutlined />,
        label: <Link to={BRAND.workbenchPath}>{BRAND.menuWorkbench}</Link>,
      },
      { key: '/bi/charts', icon: <PieChartOutlined />, label: <Link to="/bi/charts">BI 报表</Link> },
      { key: '/bi/dashboards', icon: <PieChartOutlined />, label: <Link to="/bi/dashboards">BI 看板</Link> },
    ],
  },
  {
    type: 'group',
    label: '数仓开发',
    children: [
      { key: '/datasources', icon: <DatabaseOutlined />, label: <Link to="/datasources">数据源</Link> },
      { key: '/datasets', icon: <TableOutlined />, label: <Link to="/datasets">数据集</Link> },
      { key: '/warehouse/planning', icon: <TableOutlined />, label: <Link to="/warehouse/planning">数仓规划</Link> },
      { key: '/warehouse/ods-to-dwd', icon: <TableOutlined />, label: <Link to="/warehouse/ods-to-dwd">AI 清洗到 DWD</Link> },
      { key: '/etl/flows', icon: <NodeIndexOutlined />, label: <Link to="/etl/flows">数据清洗 ETL</Link> },
      { key: '/etl/jobs', icon: <DeploymentUnitOutlined />, label: <Link to="/etl/jobs">ETL 作业</Link> },
    ],
  },
  {
    type: 'group',
    label: '指标与语义',
    children: [
      {
        key: 'semantic-submenu',
        icon: <BarChartOutlined />,
        label: '语义建模',
        children: [
          { key: '/semantic/discover', label: <Link to="/semantic/discover">语义发现</Link> },
          { key: '/semantic/metrics', label: <Link to="/semantic/metrics">指标维护</Link> },
          { key: '/semantic/derived-datasets', label: <Link to="/semantic/derived-datasets">派生数据集</Link> },
          { key: '/semantic/attribution', label: <Link to="/semantic/attribution">指标归因</Link> },
          { key: '/semantic/dimensions', label: <Link to="/semantic/dimensions">维度维护</Link> },
          { key: '/semantic/entities', label: <Link to="/semantic/entities">实体维护</Link> },
          { key: '/semantic/bindings', label: <Link to="/semantic/bindings">物理绑定</Link> },
        ],
      },
      { key: '/unity/semantics', icon: <ReadOutlined />, label: <Link to="/unity/semantics">Unity 语义</Link> },
    ],
  },
  {
    type: 'group',
    label: '知识库',
    children: [
      { key: '/standards', icon: <ReadOutlined />, label: <Link to="/standards">数据标准</Link> },
      { key: '/knowledge/terms', icon: <ReadOutlined />, label: <Link to="/knowledge/terms">业务术语</Link> },
      { key: '/knowledge/docs', icon: <FileTextOutlined />, label: <Link to="/knowledge/docs">知识文档</Link> },
    ],
  },
  {
    type: 'group',
    label: '数据资产',
    children: [
      { key: '/catalog/tccatalog', icon: <FolderOpenOutlined />, label: <Link to="/catalog/tccatalog">资产目录总览</Link> },
      { key: '/catalog/volumes', icon: <FolderOpenOutlined />, label: <Link to="/catalog/volumes">文件卷管理</Link> },
    ],
  },
  {
    type: 'group',
    label: '治理与质量',
    children: [
      { key: '/catalog/map', icon: <ApartmentOutlined />, label: <Link to="/catalog/map">数据地图</Link> },
      { key: '/project/graphs', icon: <ShareAltOutlined />, label: <Link to="/project/graphs">数据血缘</Link> },
      { key: '/quality/rules', icon: <TableOutlined />, label: <Link to="/quality/rules">数据质量</Link> },
      { key: '/governance/approvals', icon: <AuditOutlined />, label: <Link to="/governance/approvals">治理审批</Link> },
    ],
  },
  {
    type: 'group',
    label: 'AI 与运维',
    children: [
      { key: '/models', icon: <RobotOutlined />, label: <Link to="/models">模型配置</Link> },
      {
        key: '/security/guardrails',
        icon: <SafetyCertificateOutlined />,
        label: <Link to="/security/guardrails">Agent 安全</Link>,
      },
      { key: '/platform/jobs', icon: <CloudSyncOutlined />, label: <Link to="/platform/jobs">平台作业</Link> },
      { key: '/analytics/flywheel', icon: <SyncOutlined />, label: <Link to="/analytics/flywheel">数据飞轮</Link> },
      { key: '/harness/eval', icon: <AuditOutlined />, label: <Link to="/harness/eval">Harness 评测</Link> },
    ],
  },
]

export default function AppLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { token } = theme.useToken()
  const isWorkbench =
    location.pathname.startsWith(BRAND.workbenchPath) || location.pathname.startsWith('/buddy')
  const workbenchActivity = useWorkbenchActivity()
  const showWorkbenchBanner = workbenchActivity.busy && !isWorkbench
  const isQuality = location.pathname.startsWith('/quality')
  /** 顶栏下通栏画布：灰底 + 页内自管留白，避免 Layout 外边距形成顶上一片灰 */
  const isCanvasPage =
    isQuality || /^\/etl\/flows\/(new|\d+)$/.test(location.pathname)

  const [everWorkbench, setEverWorkbench] = useState(isWorkbench)
  const [workbenchEpoch, setWorkbenchEpoch] = useState(0)

  useEffect(() => {
    if (isWorkbench) setEverWorkbench(true)
  }, [isWorkbench])

  useEffect(() => {
    const onProjectChange = () => {
      workbenchStore.reset()
      setEverWorkbench(false)
      setWorkbenchEpoch((n) => n + 1)
      try {
        localStorage.removeItem('wisedata.workbench.sessionKey')
      } catch {
        /* ignore */
      }
    }
    window.addEventListener('wisedata-project-change', onProjectChange)
    return () => window.removeEventListener('wisedata-project-change', onProjectChange)
  }, [])

  const contentStyle = useMemo(() => {
    const base = { flex: 1, minHeight: 0, margin: 0, overflowX: 'hidden' as const }
    if (isWorkbench) {
      return { ...base, padding: 0, overflow: 'hidden' as const, display: 'flex' as const, flexDirection: 'column' as const }
    }
    if (isCanvasPage) {
      return { ...base, padding: 0, overflowY: 'auto' as const, background: '#f5f5f5' }
    }
    return {
      ...base,
      padding: '16px 24px 24px',
      overflowY: 'auto' as const,
      background: token.colorBgContainer,
    }
  }, [isWorkbench, isCanvasPage, token.colorBgContainer])

  const [projects, setProjects] = useState<PlatformProject[]>([])
  const loadAccessibleProjects = () => {
    authApi.myProjects().then((list) => {
      setProjects(list.map((p) => ({ id: p.id ?? 0, code: p.code, name: p.name ?? p.code })))
      const code = getProjectCode()
      if (code && !list.some((p) => p.code === code) && list.length === 1) {
        setProjectCode(list[0].code)
        setProjectCodeState(list[0].code)
      } else if (code && list.length > 1 && !list.some((p) => p.code === code)) {
        navigate('/select-project', { replace: true })
      }
    }).catch(() => setProjects([]))
  }
  const [projectCode, setProjectCodeState] = useState(getProjectCode())
  const [currentUser, setCurrentUser] = useState<PlatformUser | null>(null)
  const [openKeys, setOpenKeys] = useState<string[]>(['semantic_sub'])
  const [serverMenus, setServerMenus] = useState<AuthMenuNode[] | null>(null)

  const loadMenus = () => {
    authApi
      .menus()
      .then((r) => setServerMenus(r.menus ?? []))
      .catch(() => setServerMenus(null))
  }

  useEffect(() => {
    loadAccessibleProjects()
    authApi.me().then((u) => u.authenticated && setCurrentUser(u)).catch(() => setCurrentUser(null))
    loadMenus()
    const onProjectChange = () => {
      loadMenus()
    }
    window.addEventListener('wisedata-project-change', onProjectChange)
    return () => window.removeEventListener('wisedata-project-change', onProjectChange)
  }, [])

  useEffect(() => {
    if (
      location.pathname.startsWith('/semantic')
      || location.pathname.startsWith('/unity/semantics')
    ) {
      setOpenKeys((prev) => (prev.includes('semantic_sub') ? prev : [...prev, 'semantic_sub']))
    }
  }, [location.pathname])

  const menuWithAdmin = useMemo(() => {
    if (serverMenus && serverMenus.length > 0) {
      return buildAntdMenuItems(serverMenus)
    }
    return menuItems ?? []
  }, [serverMenus])

  const selected = useMemo(() => {
    const paths = collectMenuRouteKeys(menuWithAdmin).sort((a, b) => b.length - a.length)
    const match = paths.find((k) => k !== '/' && location.pathname.startsWith(k))
    if (match) return match
    return location.pathname === '/' ? '/' : location.pathname
  }, [location.pathname, menuWithAdmin])

  const logout = async () => {
    await authApi.logout()
    navigate('/login', { replace: true })
  }

  return (
    <Layout style={{ height: '100vh', overflow: 'hidden' }}>
      <Sider
        breakpoint="lg"
        collapsedWidth={64}
        theme="light"
        width={236}
        style={{ height: '100vh', overflow: 'hidden' }}
      >
        <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
          <div
            style={{
              flexShrink: 0,
              padding: '16px 20px',
              fontWeight: 700,
              fontSize: 16,
              color: token.colorPrimary,
            }}
          >
            <ApiOutlined /> {BRAND.siderTitle}
          </div>
          <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', overflowX: 'hidden' }}>
            <Menu
              mode="inline"
              selectedKeys={[selected || '/']}
              openKeys={openKeys}
              onOpenChange={(keys) => setOpenKeys(keys)}
              items={menuWithAdmin}
            />
          </div>
        </div>
      </Sider>
      <Layout
        style={{
          flex: 1,
          minHeight: 0,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          background: token.colorBgContainer,
        }}
      >
        <Header
          style={{
            background: token.colorBgContainer,
            padding: '0 24px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
            height: 56,
            flexShrink: 0,
          }}
        >
          <Typography.Text type="secondary">
            {isWorkbench ? BRAND.chatHeader : BRAND.platformHeader}
          </Typography.Text>
          <Space wrap>
            {currentUser ? (
              <Typography.Text type="secondary">
                {currentUser.displayName || currentUser.username}
              </Typography.Text>
            ) : null}
            <Button size="small" onClick={() => void logout()}>退出</Button>
            <Select
              style={{ width: 200 }}
              placeholder="选择项目"
              value={projects.length && isProjectAllowed(projectCode, projects) ? projectCode : undefined}
              options={projects.map((p) => ({ value: p.code, label: `${p.name} (${p.code})` }))}
              onChange={(v) => {
                setProjectCodeState(v)
                setProjectCode(v)
                navigate('/')
              }}
            />
          </Space>
        </Header>
        {showWorkbenchBanner ? (
          <Alert
            type="info"
            showIcon
            banner
            style={{ flexShrink: 0 }}
            message={(
              <Space size="middle">
                <span>{workbenchActivity.label}</span>
                <Link to={workbenchActivity.sessionKey ? `${BRAND.workbenchPath}?session=${encodeURIComponent(workbenchActivity.sessionKey)}` : BRAND.workbenchPath}>
                  返回问数工作台
                </Link>
              </Space>
            )}
          />
        ) : null}
        <Content style={contentStyle}>
          <WorkbenchVisibleProvider visible={isWorkbench}>
            {everWorkbench ? (
              <div
                className="workbench-keepalive-shell"
                style={{
                  display: isWorkbench ? 'flex' : 'none',
                  flex: isWorkbench ? 1 : undefined,
                  minHeight: 0,
                  minWidth: 0,
                  flexDirection: 'column',
                }}
              >
                <WorkbenchPage key={workbenchEpoch} />
              </div>
            ) : null}
            <div style={{ display: isWorkbench ? 'none' : 'block' }}>
              <Outlet />
            </div>
          </WorkbenchVisibleProvider>
        </Content>
      </Layout>
    </Layout>
  )
}
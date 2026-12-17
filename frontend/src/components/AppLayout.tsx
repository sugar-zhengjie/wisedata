import { useEffect, useMemo, useState } from 'react'
import { Button, Layout, Menu, Input, Select, Space, theme, Typography, type MenuProps } from 'antd'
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
  FolderOpenOutlined,
  AuditOutlined,
  CloudSyncOutlined,
  TeamOutlined,
  ProjectOutlined,
  ShareAltOutlined,
  SafetyCertificateOutlined,
  BarChartOutlined,
  PieChartOutlined,
} from '@ant-design/icons'
import { Link, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { getApiKey, getProjectCode, setApiKey, setProjectCode } from '../api/client'
import { authApi, projectApi } from '../api'
import type { PlatformProject, PlatformUser } from '../api/types'
import { BRAND } from '../brand'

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
    ],
  },
  {
    type: 'group',
    label: '数仓开发',
    children: [
      { key: '/datasources', icon: <DatabaseOutlined />, label: <Link to="/datasources">数据源</Link> },
      { key: '/datasets', icon: <TableOutlined />, label: <Link to="/datasets">数据集</Link> },
      { key: '/etl/flows', icon: <NodeIndexOutlined />, label: <Link to="/etl/flows">数据清洗 ETL</Link> },
      { key: '/etl/jobs', icon: <DeploymentUnitOutlined />, label: <Link to="/etl/jobs">ETL 作业</Link> },
      {
        key: '/project/graphs',
        icon: <ShareAltOutlined />,
        label: <Link to="/project/graphs">ODS·血缘图谱</Link>,
      },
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
      { key: '/knowledge/terms', icon: <ReadOutlined />, label: <Link to="/knowledge/terms">业务术语</Link> },
      { key: '/knowledge/docs', icon: <FileTextOutlined />, label: <Link to="/knowledge/docs">知识文档</Link> },
    ],
  },
  {
    type: 'group',
    label: '数据资产',
    children: [
      { key: '/catalog/tccatalog', icon: <FolderOpenOutlined />, label: <Link to="/catalog/tccatalog">TC Catalog</Link> },
      { key: '/catalog/volumes', icon: <FolderOpenOutlined />, label: <Link to="/catalog/volumes">Volume Catalog</Link> },
    ],
  },
  {
    type: 'group',
    label: '治理与质量',
    children: [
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
      { key: '/harness/eval', icon: <AuditOutlined />, label: <Link to="/harness/eval">Harness 评测</Link> },
    ],
  },
]

const adminMenuItems: MenuProps['items'] = [
  {
    type: 'group',
    label: '平台管理',
    children: [
      { key: '/admin/users', icon: <TeamOutlined />, label: <Link to="/admin/users">用户管理</Link> },
      { key: '/admin/projects', icon: <ProjectOutlined />, label: <Link to="/admin/projects">项目管理</Link> },
      { key: '/admin/project-members', icon: <TeamOutlined />, label: <Link to="/admin/project-members">项目成员</Link> },
    ],
  },
]

export default function AppLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { token } = theme.useToken()
  const isWorkbench =
    location.pathname.startsWith(BRAND.workbenchPath) || location.pathname.startsWith('/buddy')

  const [apiKey, setApiKeyState] = useState(getApiKey())
  const [projects, setProjects] = useState<PlatformProject[]>([])
  const [projectCode, setProjectCodeState] = useState(getProjectCode())
  const [currentUser, setCurrentUser] = useState<PlatformUser | null>(null)
  const [openKeys, setOpenKeys] = useState<string[]>(['semantic-submenu'])

  useEffect(() => {
    projectApi.list().then(setProjects).catch(() => setProjects([]))
    authApi.me().then((u) => u.authenticated && setCurrentUser(u)).catch(() => setCurrentUser(null))
  }, [])

  useEffect(() => {
    if (
      location.pathname.startsWith('/semantic')
      || location.pathname.startsWith('/unity/semantics')
    ) {
      setOpenKeys((prev) => (prev.includes('semantic-submenu') ? prev : [...prev, 'semantic-submenu']))
    }
  }, [location.pathname])

  const menuWithAdmin = useMemo(
    () => [
      ...(menuItems ?? []),
      ...(currentUser?.platformAdmin ? (adminMenuItems ?? []) : []),
    ],
    [currentUser?.platformAdmin],
  )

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
    <Layout style={{ minHeight: '100vh' }}>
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
      <Layout>
        <Header
          style={{
            background: token.colorBgContainer,
            padding: '0 24px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            borderBottom: `1px solid ${token.colorBorderSecondary}`,
            height: 56,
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
              style={{ width: 160 }}
              value={projectCode}
              options={projects.map((p) => ({ value: p.code, label: p.name }))}
              onChange={(v) => {
                setProjectCodeState(v)
                setProjectCode(v)
                window.dispatchEvent(new Event('wisedata-project-change'))
              }}
            />
            <Input.Password
              style={{ width: 220 }}
              placeholder="X-API-Key"
              value={apiKey}
              onChange={(e) => {
                setApiKeyState(e.target.value)
                setApiKey(e.target.value)
              }}
              visibilityToggle
            />
          </Space>
        </Header>
        <Content
          style={
            isWorkbench
              ? { margin: 0, padding: 0, height: 'calc(100vh - 56px)', overflow: 'hidden' }
              : { margin: 24, minHeight: 280 }
          }
        >
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  )
}
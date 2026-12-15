import { useEffect, useState } from 'react'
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
} from '@ant-design/icons'
import { Link, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { getApiKey, getProjectCode, setApiKey, setProjectCode } from '../api/client'
import { authApi, projectApi } from '../api'
import type { PlatformProject, PlatformUser } from '../api/types'
import { BRAND } from '../brand'

const { Header, Sider, Content } = Layout

const menuItems: MenuProps['items'] = [
  {
    type: 'group',
    label: '智能工作台',
    children: [
      { key: '/', icon: <HomeOutlined />, label: <Link to="/">概览</Link> },
      { key: BRAND.workbenchPath, icon: <MessageOutlined />, label: <Link to={BRAND.workbenchPath}>{BRAND.menuWorkbench}</Link> },
      { key: '/platform/jobs', icon: <CloudSyncOutlined />, label: <Link to="/platform/jobs">平台作业</Link> },
      { key: '/harness/eval', icon: <AuditOutlined />, label: <Link to="/harness/eval">Harness 评测</Link> },
      { key: '/capabilities', icon: <RobotOutlined />, label: <Link to="/capabilities">四大核心能力</Link> },
    ],
  },
  {
    type: 'group',
    label: '数据连接',
    children: [
      { key: '/datasources', icon: <DatabaseOutlined />, label: <Link to="/datasources">数据源</Link> },
      { key: '/datasets', icon: <TableOutlined />, label: <Link to="/datasets">数据集</Link> },
    ],
  },
  {
    type: 'group',
    label: '编排与知识',
    children: [
      { key: '/etl/flows', icon: <NodeIndexOutlined />, label: <Link to="/etl/flows">数据清洗 ETL</Link> },
      { key: '/etl/jobs', icon: <DeploymentUnitOutlined />, label: <Link to="/etl/jobs">ETL 作业</Link> },
      { key: '/knowledge/terms', icon: <ReadOutlined />, label: <Link to="/knowledge/terms">业务术语</Link> },
      { key: '/knowledge/docs', icon: <FileTextOutlined />, label: <Link to="/knowledge/docs">知识文档</Link> },
      { key: '/models', icon: <RobotOutlined />, label: <Link to="/models">模型配置</Link> },
    ],
  },
  {
    type: 'group',
    label: '资产与语义',
    children: [
      { key: '/catalog/tccatalog', icon: <FolderOpenOutlined />, label: <Link to="/catalog/tccatalog">TC Catalog</Link> },
      { key: '/catalog/volumes', icon: <FolderOpenOutlined />, label: <Link to="/catalog/volumes">Volume Catalog</Link> },
      { key: '/unity/semantics', icon: <ReadOutlined />, label: <Link to="/unity/semantics">Unity 语义</Link> },
      { key: '/quality/rules', icon: <TableOutlined />, label: <Link to="/quality/rules">数据质量</Link> },
      { key: '/security/guardrails', icon: <AuditOutlined />, label: <Link to="/security/guardrails">Agent 安全</Link> },
      { key: '/semantic/discover', icon: <ReadOutlined />, label: <Link to="/semantic/discover">语义发现</Link> },
      { key: '/semantic/metrics', icon: <ReadOutlined />, label: <Link to="/semantic/metrics">指标维护</Link> },
      { key: '/semantic/dimensions', icon: <ReadOutlined />, label: <Link to="/semantic/dimensions">维度维护</Link> },
      { key: '/semantic/entities', icon: <ReadOutlined />, label: <Link to="/semantic/entities">实体维护</Link> },
      { key: '/semantic/bindings', icon: <ReadOutlined />, label: <Link to="/semantic/bindings">物理绑定</Link> },
      { key: '/governance/approvals', icon: <AuditOutlined />, label: <Link to="/governance/approvals">治理审批</Link> },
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

const projectInsightItems: MenuProps['items'] = [
  {
    type: 'group',
    label: '项目图谱',
    children: [
      { key: '/project/graphs', icon: <ShareAltOutlined />, label: <Link to="/project/graphs">ODS·血缘图谱</Link> },
    ],
  },
]

export default function AppLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { token } = theme.useToken()
  const isWorkbench =
    location.pathname.startsWith(BRAND.workbenchPath) || location.pathname.startsWith('/buddy')

  const flatKeys = (menuItems ?? [])
    .flatMap((g) => (g && 'children' in g && g.children ? g.children : []))
    .map((item) => (item && 'key' in item ? String(item.key) : ''))

  const selected =
    flatKeys.find((k) => k !== '/' && location.pathname.startsWith(k)) ??
    (location.pathname === '/' ? '/' : location.pathname)

  const [apiKey, setApiKeyState] = useState(getApiKey())
  const [projects, setProjects] = useState<PlatformProject[]>([])
  const [projectCode, setProjectCodeState] = useState(getProjectCode())
  const [currentUser, setCurrentUser] = useState<PlatformUser | null>(null)

  useEffect(() => {
    projectApi.list().then(setProjects).catch(() => setProjects([]))
    authApi.me().then((u) => u.authenticated && setCurrentUser(u)).catch(() => setCurrentUser(null))
  }, [])

  const menuWithAdmin = [
    ...(menuItems ?? []),
    ...(projectInsightItems ?? []),
    ...(currentUser?.platformAdmin ? (adminMenuItems ?? []) : []),
  ]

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
        width={232}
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
            <Menu mode="inline" selectedKeys={[selected || '/']} items={menuWithAdmin} />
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
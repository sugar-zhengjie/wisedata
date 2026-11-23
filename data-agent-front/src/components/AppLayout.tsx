import { useState } from 'react'
import { Layout, Menu, Input, theme, Typography, type MenuProps } from 'antd'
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
} from '@ant-design/icons'
import { Link, Outlet, useLocation } from 'react-router-dom'
import { getApiKey, setApiKey } from '../api/client'
import { BRAND } from '../brand'

const { Header, Sider, Content } = Layout

const menuItems: MenuProps['items'] = [
  {
    type: 'group',
    label: '智能工作台',
    children: [
      { key: '/', icon: <HomeOutlined />, label: <Link to="/">概览</Link> },
      { key: '/buddy', icon: <MessageOutlined />, label: <Link to="/buddy">对话助手</Link> },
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
      { key: '/etl/flows', icon: <NodeIndexOutlined />, label: <Link to="/etl/flows">ETL 流程</Link> },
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

export default function AppLayout() {
  const location = useLocation()
  const { token } = theme.useToken()
  const isBuddy = location.pathname.startsWith('/buddy')

  const flatKeys = (menuItems ?? [])
    .flatMap((g) => (g && 'children' in g && g.children ? g.children : []))
    .map((item) => (item && 'key' in item ? String(item.key) : ''))

  const selected =
    flatKeys.find((k) => k !== '/' && location.pathname.startsWith(k)) ??
    (location.pathname === '/' ? '/' : location.pathname)

  const [apiKey, setApiKeyState] = useState(getApiKey())

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider breakpoint="lg" collapsedWidth={64} theme="light" width={232}>
        <div style={{ padding: '16px 20px', fontWeight: 700, fontSize: 16, color: token.colorPrimary }}>
          <ApiOutlined /> {BRAND.siderTitle}
        </div>
        <Menu mode="inline" selectedKeys={[selected || '/']} items={menuItems} />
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
            {isBuddy ? BRAND.chatHeader : BRAND.platformHeader}
          </Typography.Text>
          <Input.Password
            style={{ width: 280 }}
            placeholder="X-API-Key"
            value={apiKey}
            onChange={(e) => {
              setApiKeyState(e.target.value)
              setApiKey(e.target.value)
            }}
            visibilityToggle
          />
        </Header>
        <Content
          style={
            isBuddy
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
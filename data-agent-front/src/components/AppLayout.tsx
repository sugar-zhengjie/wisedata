import { useState } from 'react'
import { Layout, Menu, Input, theme, Typography } from 'antd'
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
} from '@ant-design/icons'
import { Link, Outlet, useLocation } from 'react-router-dom'
import { getApiKey, setApiKey } from '../api/client'

const { Header, Sider, Content } = Layout

const menuItems = [
  { key: '/', icon: <HomeOutlined />, label: <Link to="/">概览</Link> },
  { key: '/datasources', icon: <DatabaseOutlined />, label: <Link to="/datasources">数据源</Link> },
  { key: '/datasets', icon: <TableOutlined />, label: <Link to="/datasets">数据集</Link> },
  { key: '/etl/flows', icon: <NodeIndexOutlined />, label: <Link to="/etl/flows">ETL 流程</Link> },
  { key: '/etl/jobs', icon: <DeploymentUnitOutlined />, label: <Link to="/etl/jobs">ETL 作业</Link> },
  { key: '/knowledge/terms', icon: <ReadOutlined />, label: <Link to="/knowledge/terms">业务术语</Link> },
  { key: '/knowledge/docs', icon: <FileTextOutlined />, label: <Link to="/knowledge/docs">知识文档</Link> },
  { key: '/models', icon: <RobotOutlined />, label: <Link to="/models">模型配置</Link> },
]

export default function AppLayout() {
  const location = useLocation()
  const { token } = theme.useToken()
  const selected = menuItems.find((m) => location.pathname.startsWith(m.key) && m.key !== '/')
    ? menuItems.filter((m) => m.key !== '/').find((m) => location.pathname.startsWith(m.key))?.key
    : location.pathname === '/'
      ? '/'
      : location.pathname

  const [apiKey, setApiKeyState] = useState(getApiKey())

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider breakpoint="lg" collapsedWidth={64} theme="light" width={220}>
        <div style={{ padding: '16px 20px', fontWeight: 700, fontSize: 16, color: token.colorPrimary }}>
          <ApiOutlined /> data-agent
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
          }}
        >
          <Typography.Text type="secondary">data-agent 数据平台</Typography.Text>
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
        <Content style={{ margin: 24, minHeight: 280 }}>
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  )
}

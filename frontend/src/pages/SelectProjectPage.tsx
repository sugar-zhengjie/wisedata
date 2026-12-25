import { Button, Card, List, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { authApi } from '../api'
import type { AuthProjectSummary } from '../api/types'
import { getProjectCode, setProjectCode } from '../api/client'
import { BRAND } from '../brand'

export default function SelectProjectPage() {
  const navigate = useNavigate()
  const [projects, setProjects] = useState<AuthProjectSummary[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    authApi
      .myProjects()
      .then((list) => {
        setProjects(list)
        if (list.length === 1) {
          setProjectCode(list[0].code)
          navigate('/', { replace: true })
        }
      })
      .catch(() => message.error('无法加载可访问项目'))
      .finally(() => setLoading(false))
  }, [navigate])

  const enter = (code: string) => {
    setProjectCode(code)
    message.success(`已进入项目：${code}`)
    navigate('/', { replace: true })
  }

  return (
    <div
      style={{
        minHeight: '100vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        background: 'linear-gradient(160deg, #f0f5ff 0%, #fafafa 50%)',
        padding: 24,
      }}
    >
      <Card style={{ width: 480, maxWidth: '100%' }} loading={loading}>
        <Typography.Title level={4} style={{ marginTop: 0 }}>
          选择工作项目
        </Typography.Title>
        <Typography.Paragraph type="secondary">
          {BRAND.siderTitle} 按项目隔离数据与权限。请选择你有权访问的项目；之后可在顶栏切换。
        </Typography.Paragraph>
        {projects.length === 0 && !loading ? (
          <Typography.Text type="danger">
            当前账号未加入任何项目。请联系管理员在「项目成员」或「人员授权」中分配。
          </Typography.Text>
        ) : (
          <List
            dataSource={projects}
            renderItem={(p) => (
              <List.Item
                actions={[
                  <Button key="go" type="primary" onClick={() => enter(p.code)}>
                    进入
                  </Button>,
                ]}
              >
                <List.Item.Meta
                  title={p.name || p.code}
                  description={`代码：${p.code}${getProjectCode() === p.code ? '（上次使用）' : ''}`}
                />
              </List.Item>
            )}
          />
        )}
        <Button type="link" style={{ padding: 0 }} onClick={() => authApi.logout().then(() => navigate('/login'))}>
          切换账号
        </Button>
      </Card>
    </div>
  )
}
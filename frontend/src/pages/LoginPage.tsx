import { Button, Card, Form, Input, Typography, message } from 'antd'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { authApi } from '../api'
import { resolveProjectAfterLogin } from '../api/client'
import { BRAND } from '../brand'
import './LoginPage.css'

const LOGIN_BG = '/login-bg.jpg?v=7'

export default function LoginPage() {
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)

  const onFinish = async (values: { username: string; password: string }) => {
    setLoading(true)
    try {
      const data = await authApi.login(values.username, values.password)
      const projects = data.projects ?? (await authApi.myProjects())
      message.success('登录成功')
      if (resolveProjectAfterLogin(projects) === 'pick') {
        navigate('/select-project', { replace: true })
      } else {
        navigate('/', { replace: true })
      }
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="login-page">
      <div
        className="login-page__photo"
        style={{ backgroundImage: `url(${LOGIN_BG})` }}
        aria-hidden
      />
      <div className="login-page__aurora" aria-hidden />
      <div className="login-page__vignette" aria-hidden />
      <Card className="login-page__card">
        <Typography.Title level={3} style={{ marginTop: 0, textAlign: 'center' }}>
          {BRAND.siderTitle}
        </Typography.Title>
        <Typography.Paragraph type="secondary" style={{ textAlign: 'center', marginBottom: 24 }}>
          AI 智能数据中台 · 使用平台账号登录
        </Typography.Paragraph>
        <Form layout="vertical" onFinish={onFinish}>
          <Form.Item name="username" label="用户名" rules={[{ required: true }]}>
            <Input autoComplete="username" />
          </Form.Item>
          <Form.Item name="password" label="密码" rules={[{ required: true }]}>
            <Input.Password autoComplete="current-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading}>
            登录
          </Button>
        </Form>
      </Card>
    </div>
  )
}
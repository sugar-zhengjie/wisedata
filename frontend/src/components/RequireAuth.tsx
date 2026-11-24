import { Spin } from 'antd'
import { useEffect, useState } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { authApi } from '../api'
import { getAuthToken } from '../api/client'

export default function RequireAuth({ children }: { children: React.ReactNode }) {
  const location = useLocation()
  const [state, setState] = useState<'loading' | 'ok' | 'denied'>('loading')

  useEffect(() => {
    const token = getAuthToken()
    if (!token) {
      setState('denied')
      return
    }
    authApi
      .me()
      .then((me) => setState(me.authenticated ? 'ok' : 'denied'))
      .catch(() => setState('denied'))
  }, [])

  if (state === 'loading') {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <Spin size="large" />
      </div>
    )
  }
  if (state === 'denied') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }
  return <>{children}</>
}
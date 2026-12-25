import { Spin } from 'antd'
import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'
import { authApi } from '../api'
import { getProjectCode, isProjectAllowed, setProjectCode } from '../api/client'

export default function RequireProject({ children }: { children: React.ReactNode }) {
  const [state, setState] = useState<'loading' | 'ok' | 'pick'>('loading')

  useEffect(() => {
    authApi
      .myProjects()
      .then((list) => {
        const code = getProjectCode()
        if (list.length === 0) {
          setState('pick')
        } else if (list.length === 1) {
          if (code !== list[0].code) {
            setProjectCode(list[0].code)
          }
          setState('ok')
        } else if (code && isProjectAllowed(code, list)) {
          setState('ok')
        } else {
          setState('pick')
        }
      })
      .catch(() => setState('pick'))
  }, [])

  if (state === 'loading') {
    return (
      <div style={{ minHeight: '40vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <Spin size="large" />
      </div>
    )
  }
  if (state === 'pick') {
    return <Navigate to="/select-project" replace />
  }
  return <>{children}</>
}
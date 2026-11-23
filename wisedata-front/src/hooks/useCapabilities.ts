import { useEffect, useState } from 'react'
import { authApi } from '../api'

export function useCapabilities() {
  const [permissions, setPermissions] = useState<Set<string>>(new Set())
  const [role, setRole] = useState<string>('')
  const [platformAdmin, setPlatformAdmin] = useState(false)

  useEffect(() => {
    const load = () => {
      authApi
        .capabilities()
        .then((c) => {
          setPlatformAdmin(!!c.platformAdmin)
          setRole(typeof c.role === 'string' ? c.role : '')
          setPermissions(new Set(Array.isArray(c.permissions) ? (c.permissions as string[]) : []))
        })
        .catch(() => setPermissions(new Set()))
    }
    load()
    window.addEventListener('wisedata-project-change', load)
    return () => window.removeEventListener('wisedata-project-change', load)
  }, [])

  const can = (perm: string) => platformAdmin || permissions.has(perm)

  return { can, role, platformAdmin, permissions }
}
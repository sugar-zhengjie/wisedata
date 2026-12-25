import { createContext, useContext, type ReactNode } from 'react'

const WorkbenchVisibleContext = createContext(true)

export function WorkbenchVisibleProvider({
  visible,
  children,
}: {
  visible: boolean
  children: ReactNode
}) {
  return (
    <WorkbenchVisibleContext.Provider value={visible}>{children}</WorkbenchVisibleContext.Provider>
  )
}

/** 问数工作台是否在视口中（离页 keep-alive 时为 false） */
export function useWorkbenchVisible(): boolean {
  return useContext(WorkbenchVisibleContext)
}
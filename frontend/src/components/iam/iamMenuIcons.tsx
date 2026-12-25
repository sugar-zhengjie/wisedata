import type { ReactNode } from 'react'
import {
  ApiOutlined,
  ApartmentOutlined,
  AuditOutlined,
  BarChartOutlined,
  CloudSyncOutlined,
  DatabaseOutlined,
  DeploymentUnitOutlined,
  FileTextOutlined,
  FolderOpenOutlined,
  HomeOutlined,
  MessageOutlined,
  NodeIndexOutlined,
  PieChartOutlined,
  ProjectOutlined,
  ReadOutlined,
  RobotOutlined,
  SafetyCertificateOutlined,
  ShareAltOutlined,
  TableOutlined,
  TeamOutlined,
} from '@ant-design/icons'

const MAP: Record<string, ReactNode> = {
  HomeOutlined: <HomeOutlined />,
  MessageOutlined: <MessageOutlined />,
  PieChartOutlined: <PieChartOutlined />,
  DatabaseOutlined: <DatabaseOutlined />,
  TableOutlined: <TableOutlined />,
  NodeIndexOutlined: <NodeIndexOutlined />,
  DeploymentUnitOutlined: <DeploymentUnitOutlined />,
  BarChartOutlined: <BarChartOutlined />,
  ReadOutlined: <ReadOutlined />,
  FileTextOutlined: <FileTextOutlined />,
  FolderOpenOutlined: <FolderOpenOutlined />,
  ApartmentOutlined: <ApartmentOutlined />,
  ShareAltOutlined: <ShareAltOutlined />,
  AuditOutlined: <AuditOutlined />,
  RobotOutlined: <RobotOutlined />,
  SafetyCertificateOutlined: <SafetyCertificateOutlined />,
  CloudSyncOutlined: <CloudSyncOutlined />,
  TeamOutlined: <TeamOutlined />,
  ProjectOutlined: <ProjectOutlined />,
  ApiOutlined: <ApiOutlined />,
}

export function iamMenuIcon(name?: string | null): ReactNode | undefined {
  if (!name) return undefined
  return MAP[name]
}
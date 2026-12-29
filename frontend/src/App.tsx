import { BrowserRouter, Navigate, Route, Routes, useParams } from 'react-router-dom'

function EtlGraphLegacyRedirect() {
  const { id } = useParams()
  return <Navigate to={`/etl/flows/${id}`} replace />
}
import AppLayout from './components/AppLayout'
import WorkbenchRouteStub from './components/WorkbenchRouteStub'
import RequireAuth from './components/RequireAuth'
import RequireProject from './components/RequireProject'
import LoginPage from './pages/LoginPage'
import SelectProjectPage from './pages/SelectProjectPage'
import AdminUsersPage from './pages/AdminUsersPage'
import AdminProjectsPage from './pages/AdminProjectsPage'
import AdminRolesPage from './pages/AdminRolesPage'
import AdminMenusPage from './pages/AdminMenusPage'
import AdminAssignmentsPage from './pages/AdminAssignmentsPage'
import ProjectGraphPage from './pages/ProjectGraphPage'
import ProjectMembersPage from './pages/ProjectMembersPage'
import EtlFlowGraphPage from './pages/EtlFlowGraphPage'
import DashboardPage from './pages/DashboardPage'
import DatasourcesPage from './pages/DatasourcesPage'
import DatasetsPage from './pages/DatasetsPage'
import EtlFlowsPage from './pages/EtlFlowsPage'
import EtlFlowEditPage from './pages/EtlFlowEditPage'
import EtlJobsPage from './pages/EtlJobsPage'
import KnowledgeTermsPage from './pages/KnowledgeTermsPage'
import KnowledgeDocsPage from './pages/KnowledgeDocsPage'
import ModelsPage from './pages/ModelsPage'
import BiChartsPage from './pages/BiChartsPage'
import BiDashboardsPage from './pages/BiDashboardsPage'
import CatalogVolumesPage from './pages/CatalogVolumesPage'
import SemanticMetricsPage from './pages/SemanticMetricsPage'
import SemanticDimensionsPage from './pages/SemanticDimensionsPage'
import SemanticEntitiesPage from './pages/SemanticEntitiesPage'
import SemanticBindingsPage from './pages/SemanticBindingsPage'
import SemanticDiscoverPage from './pages/SemanticDiscoverPage'
import SemanticDerivedDatasetsPage from './pages/SemanticDerivedDatasetsPage'
import SemanticAttributionPage from './pages/SemanticAttributionPage'
import GovernanceApprovalsPage from './pages/GovernanceApprovalsPage'
import PlatformJobsPage from './pages/PlatformJobsPage'
import HarnessEvalPage from './pages/HarnessEvalPage'
import AnalyticsFlywheelPage from './pages/AnalyticsFlywheelPage'
import PlatformCapabilitiesPage from './pages/PlatformCapabilitiesPage'
import DataQualityPage from './pages/DataQualityPage'
import UnitySemanticsPage from './pages/UnitySemanticsPage'
import TcCatalogPage from './pages/TcCatalogPage'
import DataMapPage from './pages/DataMapPage'
import SecurityGuardPage from './pages/SecurityGuardPage'
import WarehousePlanningPage from './pages/WarehousePlanningPage'
import WarehouseOdsToDwdPage from './pages/WarehouseOdsToDwdPage'
import DataStandardsPage from './pages/DataStandardsPage'

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="login" element={<LoginPage />} />
        <Route
          path="select-project"
          element={(
            <RequireAuth>
              <SelectProjectPage />
            </RequireAuth>
          )}
        />
        <Route
          element={(
            <RequireAuth>
              <RequireProject>
                <AppLayout />
              </RequireProject>
            </RequireAuth>
          )}
        >
          <Route index element={<DashboardPage />} />
          <Route path="datasources" element={<DatasourcesPage />} />
          <Route path="datasets" element={<DatasetsPage />} />
          <Route path="etl/flows" element={<EtlFlowsPage />} />
          <Route path="etl/flows/new" element={<EtlFlowGraphPage />} />
          <Route path="etl/flows/:id/table" element={<EtlFlowEditPage />} />
          <Route path="etl/flows/:id" element={<EtlFlowGraphPage />} />
          <Route path="etl/flows/:id/graph" element={<EtlGraphLegacyRedirect />} />
          <Route path="etl/jobs" element={<EtlJobsPage />} />
          <Route path="knowledge/terms" element={<KnowledgeTermsPage />} />
          <Route path="knowledge/docs" element={<KnowledgeDocsPage />} />
          <Route path="models" element={<ModelsPage />} />
          <Route path="workbench" element={<WorkbenchRouteStub />} />
          <Route path="bi/charts" element={<BiChartsPage />} />
          <Route path="bi/dashboards" element={<BiDashboardsPage />} />
          <Route path="bi/dashboards/:dashboardId" element={<BiDashboardsPage />} />
          <Route path="buddy" element={<Navigate to="/workbench" replace />} />
          <Route path="catalog/volumes" element={<CatalogVolumesPage />} />
          <Route path="semantic/metrics" element={<SemanticMetricsPage />} />
          <Route path="semantic/dimensions" element={<SemanticDimensionsPage />} />
          <Route path="semantic/entities" element={<SemanticEntitiesPage />} />
          <Route path="semantic/bindings" element={<SemanticBindingsPage />} />
          <Route path="semantic/discover" element={<SemanticDiscoverPage />} />
          <Route path="semantic/derived-datasets" element={<SemanticDerivedDatasetsPage />} />
          <Route path="semantic/attribution" element={<SemanticAttributionPage />} />
          <Route path="warehouse/planning" element={<WarehousePlanningPage />} />
          <Route path="warehouse/ods-to-dwd" element={<WarehouseOdsToDwdPage />} />
          <Route path="standards" element={<DataStandardsPage />} />
          <Route path="governance/approvals" element={<GovernanceApprovalsPage />} />
          <Route path="platform/jobs" element={<PlatformJobsPage />} />
          <Route path="harness/eval" element={<HarnessEvalPage />} />
          <Route path="analytics/flywheel" element={<AnalyticsFlywheelPage />} />
          <Route path="capabilities" element={<PlatformCapabilitiesPage />} />
          <Route path="quality/rules" element={<DataQualityPage />} />
          <Route path="unity/semantics" element={<UnitySemanticsPage />} />
          <Route path="catalog/tccatalog" element={<TcCatalogPage />} />
          <Route path="catalog/map" element={<DataMapPage />} />
          <Route path="security/guardrails" element={<SecurityGuardPage />} />
          <Route path="admin/users" element={<AdminUsersPage />} />
          <Route path="admin/projects" element={<AdminProjectsPage />} />
          <Route path="admin/project-members" element={<ProjectMembersPage />} />
          <Route path="admin/roles" element={<AdminRolesPage />} />
          <Route path="admin/menus" element={<AdminMenusPage />} />
          <Route path="admin/assignments" element={<AdminAssignmentsPage />} />
          <Route path="project/graphs" element={<ProjectGraphPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

import { lazy, type ComponentType } from 'react';
import { createBrowserRouter, Navigate, type RouteObject } from 'react-router';

import { NAV_ITEMS, type RouteItem } from '@/config/navigation';
import { DepartmentSpaceLayout } from '@/features/departments/DepartmentSpaceLayout';
import { SPACE_PAGES, type SpaceSegment } from '@/features/departments/space-config';
import { BENCH_PATHS } from '@/features/bench/bench-paths';
import { BenchLayout } from '@/features/bench/BenchLayout';
import { FINANCE_PATHS } from '@/features/finance/finance-paths';
import { FinanceLayout } from '@/features/finance/FinanceLayout';
import { MarketingLayout } from '@/features/marketing/MarketingLayout';
import { VENDOR_PATHS } from '@/features/vendors/vendor-paths';
import { VendorLayout } from '@/features/vendors/VendorLayout';
import { AppShell } from '@/layouts/AppShell';

import { CHANGE_PASSWORD_PATH, ProtectedRoute } from './ProtectedRoute';
import { RequirePermission } from './RequirePermission';
import { RootLayout } from './RootLayout';

const LoginPage = lazy(() => import('@/features/auth/LoginPage'));
const ChangePasswordPage = lazy(() => import('@/features/auth/ChangePasswordPage'));
const DashboardPage = lazy(() => import('@/features/dashboard/DashboardPage'));
const UnauthorizedPage = lazy(() => import('@/pages/UnauthorizedPage'));
const NotFoundPage = lazy(() => import('@/pages/NotFoundPage'));
const UsersPage = lazy(() => import('@/features/admin/users/UsersPage'));
const DepartmentsPage = lazy(() => import('@/features/admin/departments/DepartmentsPage'));
const TeamPage = lazy(() => import('@/features/team/TeamPage'));
const TeamProfilePage = lazy(() => import('@/features/team/TeamProfilePage'));
const TasksPage = lazy(() => import('@/features/tasks/TasksPage'));
const MyTasksPage = lazy(() => import('@/features/my-work/MyTasksPage'));
const WorkloadPage = lazy(() => import('@/features/workload/WorkloadPage'));
const TicketsPage = lazy(() => import('@/features/tickets/TicketsPage'));
const MyTicketsPage = lazy(() => import('@/features/my-work/MyTicketsPage'));
const SlaPage = lazy(() => import('@/features/sla/SlaPage'));
const ProjectsPage = lazy(() => import('@/features/projects/ProjectsPage'));
const ProjectDetailPage = lazy(() => import('@/features/projects/ProjectDetailPage'));
const ApprovalsPage = lazy(() => import('@/features/approvals/ApprovalsPage'));
const AnnouncementsPage = lazy(() => import('@/features/announcements/AnnouncementsPage'));
const KnowledgeBasePage = lazy(() => import('@/features/knowledge/KnowledgeBasePage'));
const ArticlePage = lazy(() => import('@/features/knowledge/ArticlePage'));
const DocumentsPage = lazy(() => import('@/features/documents/DocumentsPage'));
const ToolsLicencesPage = lazy(() => import('@/features/tools-licences/ToolsLicencesPage'));
const PocDirectoryPage = lazy(() => import('@/features/poc-directory/PocDirectoryPage'));
const CalendarPage = lazy(() => import('@/features/calendar/CalendarPage'));
const MarketingDashboardPage = lazy(() => import('@/features/marketing/dashboard/MarketingDashboardPage'));
const SeoRankingsPage = lazy(() => import('@/features/marketing/seo/SeoRankingsPage'));
const SeoPageDetailPage = lazy(() => import('@/features/marketing/seo/SeoPageDetailPage'));
const TargetsPage = lazy(() => import('@/features/marketing/targets/TargetsPage'));
const ActivitiesPage = lazy(() => import('@/features/marketing/activities/ActivitiesPage'));
const ActivityDetailPage = lazy(() => import('@/features/marketing/activities/ActivityDetailPage'));
const EmailCampaignsPage = lazy(() => import('@/features/marketing/email/EmailCampaignsPage'));
const PaidCampaignsPage = lazy(() => import('@/features/marketing/paid/PaidCampaignsPage'));
const LeadsPage = lazy(() => import('@/features/marketing/leads/LeadsPage'));
const MarketingReportPage = lazy(() => import('@/features/marketing/reports/MarketingReportPage'));
const ReportsPage = lazy(() => import('@/features/reports/ReportsPage'));
const BacklinksPage = lazy(() => import('@/features/marketing/backlinks/BacklinksPage'));
const ContentPage = lazy(() => import('@/features/marketing/content/ContentPage'));
const SettingsPage = lazy(() => import('@/features/admin/settings/SettingsPage'));
const AuditLogsPage = lazy(() => import('@/features/admin/audit/AuditLogsPage'));
const RecycleBinPage = lazy(() => import('@/features/recycle-bin/RecycleBinPage'));
const BackupsPage = lazy(() => import('@/features/backups/BackupsPage'));
const EmployeesPage = lazy(() => import('@/features/celebrations/EmployeesPage'));
const ImportantDaysPage = lazy(() => import('@/features/celebrations/ImportantDaysPage'));
const EventsPage = lazy(() => import('@/features/celebrations/EventsPage'));
const LinkedInPostsPage = lazy(() => import('@/features/celebrations/LinkedInPostsPage'));
const BenchDashboardPage = lazy(() => import('@/features/bench/BenchDashboardPage'));
const BenchListPage = lazy(() => import('@/features/bench/BenchListPage'));
const ConsultantsPage = lazy(() => import('@/features/bench/ConsultantsPage'));
const ConsultantProfilePage = lazy(() => import('@/features/bench/ConsultantProfilePage'));
const AllocationsPage = lazy(() => import('@/features/bench/AllocationsPage'));
const EngagementsPage = lazy(() => import('@/features/bench/EngagementsPage'));
const ClientsPage = lazy(() => import('@/features/bench/ClientsPage'));
const VendorsPage = lazy(() => import('@/features/vendors/VendorsPage'));
const VendorPage = lazy(() => import('@/features/vendors/VendorPage'));
const ContractsPage = lazy(() => import('@/features/vendors/ContractsPage'));
const RenewalsPage = lazy(() => import('@/features/vendors/RenewalsPage'));
const FinanceDashboardPage = lazy(() => import('@/features/finance/FinanceDashboardPage'));
const LicencesPage = lazy(() => import('@/features/finance/LicencesPage'));
const ExpensesPage = lazy(() => import('@/features/finance/ExpensesPage'));
const BudgetsPage = lazy(() => import('@/features/finance/BudgetsPage'));
const ExchangeRatesPage = lazy(() => import('@/features/finance/ExchangeRatesPage'));

const DepartmentOverviewPage = lazy(() => import('@/features/departments/DepartmentOverviewPage'));

/** The pages of a department section: the shared pages, limited to the department by DepartmentSpaceLayout. */
const SPACE_PAGE_COMPONENTS: Record<SpaceSegment, ComponentType> = {
  '': DepartmentOverviewPage,
  tasks: TasksPage,
  tickets: TicketsPage,
  projects: ProjectsPage,
  documents: DocumentsPage,
  tools: ToolsLicencesPage,
  team: TeamPage,
};

/** The page for every sidebar entry, by path. */
const IMPLEMENTED_PAGES: Record<string, ComponentType> = {
  '/dashboard': DashboardPage,
  '/admin/users': UsersPage,
  '/admin/departments': DepartmentsPage,
  '/team': TeamPage,
  '/tasks': TasksPage,
  '/my/tasks': MyTasksPage,
  '/workload': WorkloadPage,
  '/tickets': TicketsPage,
  '/my/tickets': MyTicketsPage,
  '/sla': SlaPage,
  '/projects': ProjectsPage,
  '/approvals': ApprovalsPage,
  '/announcements': AnnouncementsPage,
  '/knowledge-base': KnowledgeBasePage,
  '/documents': DocumentsPage,
  '/tools-licences': ToolsLicencesPage,
  '/poc-directory': PocDirectoryPage,
  '/celebrations/employees': EmployeesPage,
  '/celebrations/important-days': ImportantDaysPage,
  '/celebrations/events': EventsPage,
  '/celebrations/linkedin-posts': LinkedInPostsPage,
  '/my/calendar': CalendarPage,
  '/digital-marketing': MarketingDashboardPage,
  '/digital-marketing/seo': SeoRankingsPage,
  '/digital-marketing/targets': TargetsPage,
  '/digital-marketing/activities': ActivitiesPage,
  '/digital-marketing/email-campaigns': EmailCampaignsPage,
  '/digital-marketing/paid-campaigns': PaidCampaignsPage,
  '/digital-marketing/leads': LeadsPage,
  '/digital-marketing/reports': MarketingReportPage,
  '/reports': ReportsPage,
  '/digital-marketing/backlinks': BacklinksPage,
  '/digital-marketing/content': ContentPage,
  '/admin/settings': SettingsPage,
  '/admin/audit-logs': AuditLogsPage,
  '/admin/recycle-bin': RecycleBinPage,
  '/admin/backups': BackupsPage,
};

/** Detail routes that are not sidebar entries. */
const detailRoutes: RouteObject[] = [
  {
    path: '/departments/:code',
    element: <DepartmentSpaceLayout />,
    children: SPACE_PAGES.map(({ segment, permission }) => {
      const Page = SPACE_PAGE_COMPONENTS[segment];
      const element = (
        <RequirePermission permission={permission}>
          <Page />
        </RequirePermission>
      );
      return segment === '' ? { index: true, element } : { path: segment, element };
    }),
  },
  // Department tools: the sidebar lists only tools switched on and permitted (/api/department-tools); the page and the
  // server's /api/modules/{key}/ check enforce the same. Each tool's layout (ToolLayout) turns away a tool that is off
  // or not permitted; a /tools/ path without a built tool is the not-found page.
  {
    path: BENCH_PATHS.dashboard,
    element: <BenchLayout />,
    children: [
      { index: true, element: <BenchDashboardPage /> },
      { path: 'on-bench', element: <BenchListPage /> },
      { path: 'consultants', element: <ConsultantsPage /> },
      { path: 'consultants/:id', element: <ConsultantProfilePage /> },
      { path: 'allocations', element: <AllocationsPage /> },
      { path: 'engagements', element: <EngagementsPage /> },
      { path: 'clients', element: <ClientsPage /> },
    ],
  },
  {
    path: VENDOR_PATHS.vendors,
    element: <VendorLayout />,
    children: [
      { index: true, element: <VendorsPage /> },
      { path: 'contracts', element: <ContractsPage /> },
      { path: 'renewals', element: <RenewalsPage /> },
      { path: ':id', element: <VendorPage /> },
    ],
  },
  {
    path: FINANCE_PATHS.dashboard,
    element: <FinanceLayout />,
    children: [
      { index: true, element: <FinanceDashboardPage /> },
      { path: 'licences', element: <LicencesPage /> },
      { path: 'expenses', element: <ExpensesPage /> },
      { path: 'budgets', element: <BudgetsPage /> },
      { path: 'exchange-rates', element: <ExchangeRatesPage /> },
    ],
  },
  {
    path: '/team/:id',
    element: (
      <RequirePermission permission="TEAM_VIEW">
        <TeamProfilePage />
      </RequirePermission>
    ),
  },
  {
    path: '/projects/:id',
    element: (
      <RequirePermission permission="PROJECT_VIEW">
        <ProjectDetailPage />
      </RequirePermission>
    ),
  },
  {
    path: '/knowledge-base/:slug',
    element: (
      <RequirePermission permission="KB_VIEW">
        <ArticlePage />
      </RequirePermission>
    ),
  },
];

/** Marketing detail routes sit inside MarketingLayout too, so the selected month carries over. */
const marketingDetailRoutes: RouteObject[] = [
  {
    path: '/digital-marketing/seo/pages/:id',
    element: (
      <RequirePermission permission={['MARKETING_VIEW', 'SEO_VIEW']}>
        <SeoPageDetailPage />
      </RequirePermission>
    ),
  },
  {
    path: '/digital-marketing/activities/:id',
    element: (
      <RequirePermission permission="MARKETING_VIEW">
        <ActivityDetailPage />
      </RequirePermission>
    ),
  },
];

function moduleRoute(item: RouteItem): RouteObject {
  const Page = IMPLEMENTED_PAGES[item.path];
  if (!Page) throw new Error(`No page registered for ${item.path}`);
  return {
    path: item.path,
    element: (
      <RequirePermission permission={item.requires}>
        <Page />
      </RequirePermission>
    ),
  };
}

/** Digital Marketing pages share one layout, which keeps the month/year/owner filters while moving between them. */
const moduleRoutes: RouteObject[] = [
  ...NAV_ITEMS.filter((item) => item.sectionId !== 'digital-marketing').map(moduleRoute),
  { element: <MarketingLayout />, children: [...NAV_ITEMS.filter((item) => item.sectionId === 'digital-marketing').map(moduleRoute), ...marketingDetailRoutes] },
];

export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    children: [
      { path: '/login', element: <LoginPage /> },
      {
        element: <ProtectedRoute />,
        children: [
          { path: CHANGE_PASSWORD_PATH, element: <ChangePasswordPage /> },
          {
            element: <AppShell />,
            children: [
              { index: true, element: <Navigate to="/dashboard" replace /> },
              ...moduleRoutes,
              ...detailRoutes,
              { path: '/unauthorized', element: <UnauthorizedPage /> },
              { path: '*', element: <NotFoundPage /> },
            ],
          },
        ],
      },
    ],
  },
];

export const router = createBrowserRouter(routes);

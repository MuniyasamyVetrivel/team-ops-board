import { BriefcaseBusiness, ChartPie, ClipboardList, Code, FileText, FolderKanban, Headset, IdCard, KeyRound, Landmark, LayoutDashboard, LifeBuoy, Palette, ShieldCheck, Smartphone, UserSearch, Users, type LucideIcon } from 'lucide-react';

import type { PermissionCode } from '@/features/auth/permissions';

/**
 * Departments with a section in the sidebar, by department code, in sidebar order. Their names come from the server.
 * Digital Marketing has its own section with its own pages (config/navigation.ts).
 */
export const DEPARTMENT_SECTIONS: { code: string; icon: LucideIcon }[] = [
  { code: 'HR', icon: IdCard },
  { code: 'TA', icon: UserSearch },
  { code: 'GRAPHICS', icon: Palette },
  { code: 'IT', icon: Headset },
  { code: 'CYBERSEC', icon: ShieldCheck },
  { code: 'FINANCE', icon: Landmark },
  { code: 'WEBDEV', icon: Code },
  { code: 'APPDEV', icon: Smartphone },
  { code: 'DATA', icon: ChartPie },
  { code: 'PRESALES', icon: BriefcaseBusiness },
];

export type SpaceSegment = '' | 'tasks' | 'tickets' | 'projects' | 'documents' | 'tools' | 'team';

/** The pages every department section has: the shared pages, showing that department's records only. */
export const SPACE_PAGES: { segment: SpaceSegment; label: string; icon: LucideIcon; permission?: PermissionCode }[] = [
  { segment: '', label: 'Overview', icon: LayoutDashboard },
  { segment: 'tasks', label: 'Tasks', icon: ClipboardList, permission: 'TASK_VIEW' },
  { segment: 'tickets', label: 'Tickets', icon: LifeBuoy, permission: 'TICKET_VIEW' },
  { segment: 'projects', label: 'Projects', icon: FolderKanban, permission: 'PROJECT_VIEW' },
  { segment: 'documents', label: 'Documents', icon: FileText, permission: 'DOCUMENT_VIEW' },
  { segment: 'tools', label: 'Tools & Licences', icon: KeyRound },
  { segment: 'team', label: 'Team', icon: Users, permission: 'TEAM_VIEW' },
];

/** The route of a department section's page, e.g. /departments/hr/tasks. */
export function spacePath(code: string, segment: SpaceSegment = ''): string {
  return `/departments/${code.toLowerCase()}${segment && `/${segment}`}`;
}

import { X } from 'lucide-react';
import { Fragment, useMemo } from 'react';

import { visibleNavigation, type NavSection } from '@/config/navigation';
import { useAuth } from '@/features/auth/use-auth';
import { DEPARTMENT_SECTIONS } from '@/features/departments/space-config';
import { useDepartmentSpaces } from '@/features/departments/spaces';
import { useDepartmentTools } from '@/features/modules/api';
import { moduleIcon, toolPath } from '@/features/modules/module-icons';
import { cn } from '@/lib/utils';

import { BrandMark } from './BrandMark';
import { DepartmentNav } from './DepartmentNav';
import { SidebarLink } from './SidebarLink';

interface SidebarProps {
  mobileOpen: boolean;
  onNavigate: () => void;
}

const CLOSING_SECTIONS = ['analytics', 'department-tools', 'administration'];

/** Navy sidebar. The active item is brand blue with a small amber indicator on its left edge. */
export function Sidebar({ mobileOpen, onNavigate }: SidebarProps) {
  const { user } = useAuth();
  // Department tools come from the server: switched on for the user's departments and permitted to them.
  const tools = useDepartmentTools(user !== null && !user.mustChangePassword);
  // Department sections: the user's own departments, every one for the Super Admin.
  const spaces = useDepartmentSpaces(user !== null && !user.mustChangePassword);
  const departments = useMemo(() => (spaces.data ?? []).filter((s) => DEPARTMENT_SECTIONS.some((d) => d.code === s.code)), [spaces.data]);
  const sections = useMemo(() => {
    if (!user) return [];
    const navigation = visibleNavigation(user);
    // A tool shown under a department isn't repeated here.
    const others = (tools.data ?? []).filter((tool) => !departments.some((d) => d.tools.some((t) => t.key === tool.key)));
    if (others.length === 0) return navigation;
    const toolsSection: NavSection = {
      id: 'department-tools',
      label: 'Department tools',
      items: others.map((tool) => ({ label: tool.name, path: toolPath(tool.key), icon: moduleIcon(tool.icon), description: tool.description })),
    };
    // Before Administration, after the everyday sections.
    const adminIndex = navigation.findIndex((section) => section.id === 'administration');
    const at = adminIndex < 0 ? navigation.length : adminIndex;
    return [...navigation.slice(0, at), toolsSection, ...navigation.slice(at)];
  }, [user, tools.data, departments]);
  // Departments follow Digital Marketing, before the closing sections.
  const closingIndex = sections.findIndex((section) => CLOSING_SECTIONS.includes(section.id));
  const departmentsAt = closingIndex < 0 ? sections.length : closingIndex;
  const departmentNav = departments.length > 0 && <DepartmentNav spaces={departments} onNavigate={onNavigate} />;

  return (
    <>
      {mobileOpen && <div className="fixed inset-0 z-40 bg-navy-950/50 backdrop-blur-[2px] lg:hidden" aria-hidden onClick={onNavigate} />}
      <aside
        className={cn(
          'fixed inset-y-0 left-0 z-50 flex w-64 flex-col border-r border-sidebar-border bg-sidebar text-sidebar-foreground transition-transform lg:sticky lg:top-0 lg:h-svh lg:translate-x-0',
          mobileOpen ? 'translate-x-0' : '-translate-x-full',
        )}
        aria-label="Main navigation"
      >
        <div className="flex h-16 shrink-0 items-center justify-between px-5">
          <BrandMark inverted />
          <button
            type="button"
            className="flex size-9 items-center justify-center rounded-lg text-sidebar-foreground outline-none hover:bg-sidebar-hover hover:text-white focus-visible:ring-2 focus-visible:ring-white/40 lg:hidden"
            onClick={onNavigate}
            aria-label="Close navigation"
          >
            <X className="size-5" aria-hidden />
          </button>
        </div>

        <nav className="flex-1 overflow-y-auto px-3 pt-4 pb-6 [scrollbar-color:var(--color-navy-700)_transparent] [scrollbar-width:thin]">
          {sections.map((section, index) => (
            <Fragment key={section.id}>
              {index === departmentsAt && departmentNav}
              <div className="mb-6 last:mb-0">
                {section.label && <p className="mb-2 px-3 text-[11px] font-semibold tracking-[0.08em] text-sidebar-muted uppercase">{section.label}</p>}
                <ul className="space-y-0.5">
                  {section.items.map((item) => (
                    <li key={item.path}>
                      <SidebarLink to={item.path} end={item.path === '/digital-marketing'} label={item.label} icon={item.icon} onNavigate={onNavigate} />
                    </li>
                  ))}
                </ul>
              </div>
            </Fragment>
          ))}
          {departmentsAt === sections.length && departmentNav}
        </nav>
      </aside>
    </>
  );
}

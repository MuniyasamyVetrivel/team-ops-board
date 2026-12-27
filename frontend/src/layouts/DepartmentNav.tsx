import { ChevronDown } from 'lucide-react';
import { useState } from 'react';
import { useLocation } from 'react-router';

import { hasPermission } from '@/features/auth/permissions';
import { useAuth } from '@/features/auth/use-auth';
import { DEPARTMENT_SECTIONS, SPACE_PAGES, spacePath } from '@/features/departments/space-config';
import type { DepartmentSpace } from '@/features/departments/spaces';
import { moduleIcon, toolPath } from '@/features/modules/module-icons';
import { cn } from '@/lib/utils';

import { SidebarLink } from './SidebarLink';

/** The sidebar's Departments: one collapsible group per department, open for the current one (or the only one). */
export function DepartmentNav({ spaces, onNavigate }: { spaces: DepartmentSpace[]; onNavigate: () => void }) {
  const { user } = useAuth();
  const { pathname } = useLocation();
  const [toggled, setToggled] = useState<Record<string, boolean>>({});

  return (
    <div className="mb-6">
      <p className="mb-2 px-3 text-[11px] font-semibold tracking-[0.08em] text-sidebar-muted uppercase">Departments</p>
      <ul className="space-y-0.5">
        {DEPARTMENT_SECTIONS.map(({ code, icon: Icon }) => {
          const space = spaces.find((s) => s.code === code);
          if (!space) return null;
          const root = spacePath(code);
          const open = toggled[code] ?? (spaces.length === 1 || pathname === root || pathname.startsWith(`${root}/`));
          const listId = `department-nav-${code.toLowerCase()}`;
          return (
            <li key={code}>
              <button
                type="button"
                aria-expanded={open}
                aria-controls={listId}
                onClick={() => setToggled((current) => ({ ...current, [code]: !open }))}
                className="flex min-h-10 w-full items-center gap-3 rounded-lg px-3 py-2 text-left text-sm font-medium transition-colors outline-none hover:bg-sidebar-hover hover:text-white focus-visible:ring-2 focus-visible:ring-white/40"
              >
                <Icon className="size-[18px] shrink-0 text-sidebar-muted" aria-hidden />
                <span className="min-w-0 flex-1 leading-snug break-words">{space.name}</span>
                <ChevronDown className={cn('size-4 shrink-0 text-sidebar-muted transition-transform', open && 'rotate-180')} aria-hidden />
              </button>
              {open && (
                <ul id={listId} className="mt-0.5 ml-3 space-y-0.5 border-l border-sidebar-border pl-2">
                  {SPACE_PAGES.filter((page) => !page.permission || hasPermission(user, page.permission)).map((page) => (
                    <li key={page.segment}>
                      <SidebarLink to={spacePath(code, page.segment)} end={page.segment === ''} label={page.label} icon={page.icon} onNavigate={onNavigate} />
                    </li>
                  ))}
                  {space.tools.map((tool) => (
                    <li key={tool.key}>
                      <SidebarLink to={toolPath(tool.key)} label={tool.name} icon={moduleIcon(tool.icon)} onNavigate={onNavigate} />
                    </li>
                  ))}
                </ul>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

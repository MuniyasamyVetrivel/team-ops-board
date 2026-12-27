import type { LucideIcon } from 'lucide-react';
import { NavLink } from 'react-router';

import { cn } from '@/lib/utils';

interface SidebarLinkProps {
  to: string;
  label: string;
  icon: LucideIcon;
  /** Only active on exactly this path. */
  end?: boolean;
  onNavigate: () => void;
}

/** One sidebar entry. The active one is brand blue with a small amber indicator on its left edge. */
export function SidebarLink({ to, label, icon: Icon, end, onNavigate }: SidebarLinkProps) {
  return (
    <NavLink
      to={to}
      end={end}
      onClick={onNavigate}
      className={({ isActive }) =>
        cn(
          'relative flex min-h-10 items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors outline-none focus-visible:ring-2 focus-visible:ring-white/40',
          isActive ? 'bg-sidebar-active text-white shadow-sm' : 'hover:bg-sidebar-hover hover:text-white',
        )
      }
    >
      {({ isActive }) => (
        <>
          {isActive && <span className="absolute top-2 bottom-2 -left-3 w-1 rounded-r-full bg-highlight" aria-hidden />}
          <Icon className={cn('size-[18px] shrink-0', isActive ? 'text-white' : 'text-sidebar-muted')} aria-hidden />
          {/* Long labels wrap to a second line rather than being cut off. */}
          <span className="min-w-0 leading-snug break-words">{label}</span>
        </>
      )}
    </NavLink>
  );
}

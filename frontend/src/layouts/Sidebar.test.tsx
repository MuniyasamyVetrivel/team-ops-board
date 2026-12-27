import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { DepartmentTool } from '@/features/modules/api';
import { api } from '@/lib/api/client';
import { makeUser, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import { Sidebar } from './Sidebar';

const originalAdapter = api.defaults.adapter;

const recruiter = makeUser(['EMPLOYEE'], [...webEmployee.permissions]);

describe('Sidebar department tools', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it('lists the tools switched on and permitted, linking to each', async () => {
    const tools: DepartmentTool[] = [
      {
        key: 'bench',
        name: 'Bench Management',
        icon: 'Users',
        description: 'Consultants',
        canEdit: false,
      },
    ];
    mockApi({ 'GET /department-tools': () => tools });
    renderPage(<Sidebar mobileOpen={false} onNavigate={vi.fn()} />, recruiter);

    const link = await screen.findByRole('link', { name: 'Bench Management' });
    expect(link).toHaveAttribute('href', '/tools/bench');
    expect(screen.getByText('Department tools')).toBeInTheDocument();
  });

  it('hides the section when no tool is available', async () => {
    const adapter = mockApi({ 'GET /department-tools': () => [] });
    renderPage(<Sidebar mobileOpen={false} onNavigate={vi.fn()} />, recruiter);

    expect(await screen.findByRole('link', { name: 'My Tasks' })).toBeInTheDocument();
    await vi.waitFor(() => expect(adapter).toHaveBeenCalled());
    expect(screen.queryByText('Department tools')).not.toBeInTheDocument();
  });

  it('groups the shared pages and tools under each of the user\'s departments', async () => {
    const bench: DepartmentTool = { key: 'bench', name: 'Bench Management', icon: 'Users', description: 'Consultants', canEdit: false };
    mockApi({
      'GET /department-tools': () => [bench],
      'GET /department-spaces': () => [
        { id: 3, name: 'People & Human Resources (HR)', code: 'HR', tools: [bench] },
        { id: 4, name: 'Cybersecurity', code: 'CYBERSEC', tools: [] },
        { id: 9, name: 'Payroll', code: 'PAYROLL', tools: [] },
      ],
    });
    renderPage(<Sidebar mobileOpen={false} onNavigate={vi.fn()} />, recruiter);

    const hr = await screen.findByRole('button', { name: 'People & Human Resources (HR)' });
    expect(screen.queryByRole('button', { name: 'Payroll' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Overview' })).not.toBeInTheDocument();

    await userEvent.click(hr);
    expect(screen.getByRole('link', { name: 'Overview' })).toHaveAttribute('href', '/departments/hr');
    expect(screen.getAllByRole('link', { name: 'Tasks' }).map((a) => a.getAttribute('href'))).toEqual(['/tasks', '/departments/hr/tasks']);
    expect(screen.getByRole('link', { name: 'Bench Management' })).toHaveAttribute('href', '/tools/bench');
    expect(screen.queryByText('Department tools')).not.toBeInTheDocument();
  });
});

import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';

import type { UserDetail, UserProfileInput } from '@/features/admin/users/api';
import type { CurrentUser } from '@/features/auth/types';
import { UserMenu } from '@/layouts/UserMenu';
import { api } from '@/lib/api/client';
import { makeUser, superAdmin, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import type { TeamMemberProfile } from './api';
import TeamProfilePage from './TeamProfilePage';

const originalAdapter = api.defaults.adapter;

function renderOwnProfile(viewer: CurrentUser) {
  const { id, fullName, firstName, lastName, email, department } = viewer;
  const profile: TeamMemberProfile = {
    member: { id, fullName, firstName, lastName, email, department, jobTitle: null, manager: null, phone: null, location: null, workingHours: null, status: 'ACTIVE', employeeId: 'EMP001_IN', photoVersion: null },
    roles: viewer.roles,
    memberSince: '2025-01-06T00:00:00Z',
    directReports: [],
    canViewWork: false,
  };
  const detail: UserDetail = {
    id, email, firstName, lastName, fullName, department, employeeId: 'EMP001_IN', photoVersion: null, jobTitle: null, phone: null, location: null, workingHours: null, timeZone: null,
    weeklyCapacityHours: 40, reportsTo: null, status: 'ACTIVE', lastLoginAt: null, mustChangePassword: false, createdAt: '2025-01-06T00:00:00Z',
    roles: viewer.roles, directPermissions: [], effectivePermissions: [],
  };
  const saved: UserProfileInput[] = [];
  mockApi({
    [`GET /team/${id}`]: () => profile,
    [`GET /users/${id}`]: () => detail,
    [`PUT /users/${id}`]: (config) => {
      const input = JSON.parse(config.data as string) as UserProfileInput;
      saved.push(input);
      return { ...detail, ...input };
    },
    'GET /departments': () => [{ ...department, description: null, status: 'ACTIVE', manager: null }],
    'GET /team': () => ({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 }),
  });
  renderPage(
    <>
      <UserMenu />
      <Routes>
        <Route path="/team/:id" element={<TeamProfilePage />} />
        <Route path="*" element={null} />
      </Routes>
    </>,
    viewer,
    '/dashboard',
  );
  return saved;
}

describe('Editing your own profile', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it('lets an admin change their details from the account menu, except the fixed email', async () => {
    const saved = renderOwnProfile(superAdmin);
    await userEvent.click(screen.getByRole('button', { name: /Rakesh/ }));
    await userEvent.click(await screen.findByRole('menuitem', { name: 'Edit my profile' }));

    const employeeId = await screen.findByLabelText(/^Employee ID/);
    await userEvent.clear(employeeId);
    await userEvent.type(employeeId, 'EMP009_IN');
    expect(screen.getByLabelText(/^Work email/)).toHaveAttribute('readonly');
    await userEvent.type(screen.getByLabelText(/^Phone/), '555 0100');
    await userEvent.click(screen.getByRole('button', { name: 'Save profile' }));

    await waitFor(() => expect(saved).toHaveLength(1));
    expect(saved[0]).toMatchObject({ employeeId: 'EMP009_IN', email: superAdmin.email, phone: '555 0100' });
  });

  it('offers to add missing phone, location and working hours on their own profile', async () => {
    const saved = renderOwnProfile(superAdmin);
    await userEvent.click(screen.getByRole('button', { name: /Rakesh/ }));
    await userEvent.click(await screen.findByRole('menuitem', { name: 'My profile' }));
    expect(await screen.findByRole('button', { name: 'Add phone' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add location' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Add working hours' }));

    await userEvent.type(await screen.findByLabelText(/^Location/), 'Chennai');
    await userEvent.type(screen.getByLabelText(/^Working hours/), '09:30 – 18:30 IST');
    await userEvent.click(screen.getByRole('button', { name: 'Save profile' }));
    await waitFor(() => expect(saved).toHaveLength(1));
    expect(saved[0]).toMatchObject({ location: 'Chennai', workingHours: '09:30 – 18:30 IST' });
  });

  it('is not offered to people who cannot manage users', async () => {
    renderOwnProfile(makeUser(['EMPLOYEE'], webEmployee.permissions, { fullName: 'Karthik Raj' }));
    await userEvent.click(screen.getByRole('button', { name: /Karthik/ }));
    await userEvent.click(await screen.findByRole('menuitem', { name: 'My profile' }));
    await screen.findByText('(you)');
    expect(screen.queryByRole('button', { name: 'Add phone' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit my profile' })).not.toBeInTheDocument();
  });
});

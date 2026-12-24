import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';

import type { CurrentUser } from '@/features/auth/types';
import type { Licence, SaveLicenceInput } from '@/features/finance/api';
import { api } from '@/lib/api/client';
import { page } from '@/test/celebration-fixtures';
import { licence } from '@/test/finance-fixtures';
import { makeUser, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import type { ToolsContext } from './api';
import ToolsLicencesPage from './ToolsLicencesPage';

const originalAdapter = api.defaults.adapter;

const manager = makeUser(['DEPARTMENT_MANAGER'], webEmployee.permissions, { id: 21, fullName: 'Meera Iyer' });

function context(overrides: Partial<ToolsContext> = {}): ToolsContext {
  return {
    today: '2026-10-19',
    baseCurrency: 'AUD',
    defaultCurrency: 'AUD',
    currencies: ['INR', 'AUD', 'USD', 'NZD', 'GBP', 'EUR', 'SGD'],
    departments: [{ id: 2, name: 'Engineering', code: 'ENG' }],
    canCreate: true,
    seesAllDepartments: false,
    passwordsAvailable: true,
    ...overrides,
  };
}

const canva = licence({
  id: 12,
  name: 'Canva',
  planName: 'Teams',
  billingCycle: 'YEARLY',
  cost: null,
  costPerLicence: 120,
  totalCost: 600,
  currency: 'AUD',
  renewalDecision: 'RENEW',
  autoRenewal: true,
  hasPassword: true,
  canEdit: true,
  canManage: true,
});

function renderTools({ user = manager, ctx = context(), tool = canva, path = '/tools-licences' }: { user?: CurrentUser; ctx?: ToolsContext; tool?: Licence; path?: string } = {}) {
  const saved: SaveLicenceInput[] = [];
  const reveals: number[] = [];
  const adapter = mockApi({
    'GET /tools-licences/context': () => ctx,
    'GET /tools-licences': () => page([tool]),
    [`GET /tools-licences/${tool.id}`]: () => tool,
    [`POST /tools-licences/${tool.id}/password`]: () => {
      reveals.push(tool.id);
      return { password: 'S3cret-pass' };
    },
    'GET /department-tools': () => [],
    'GET /departments': () => [{ id: 2, name: 'Engineering', code: 'ENG', description: null, status: 'ACTIVE', manager: null }],
    'POST /tools-licences': (config) => {
      const input = JSON.parse(config.data as string) as SaveLicenceInput;
      saved.push(input);
      return licence({ id: 30, name: input.name, canEdit: true });
    },
  });
  renderPage(<ToolsLicencesPage />, user, path);
  return { adapter, saved, reveals };
}

describe('ToolsLicencesPage', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it('lists the department’s tools with their cost, renewal and decision', async () => {
    renderTools();

    const row = (await screen.findByRole('button', { name: 'Canva' })).closest('tr')!;
    expect(within(row).getByText(/600\.00 \/ year/)).toBeInTheDocument();
    expect(within(row).getByText('Renew')).toBeInTheDocument();
    expect(within(row).getByText('Auto')).toBeInTheDocument();
    expect(within(row).getByLabelText('Password saved')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New tool' })).toBeInTheDocument();
    // One department: no department filter.
    expect(screen.queryByRole('combobox', { name: 'Department' })).not.toBeInTheDocument();
  });

  it('reveals a saved password to the tool’s editors only when asked', async () => {
    const { reveals } = renderTools({ path: '/tools-licences?tool=12' });

    const account = await screen.findByRole('region', { name: 'Account and sign-in' });
    expect(within(account).queryByText('S3cret-pass')).not.toBeInTheDocument();
    expect(reveals).toHaveLength(0);
    await userEvent.click(within(account).getByRole('button', { name: 'Reveal' }));
    expect(await within(account).findByText('S3cret-pass')).toBeInTheDocument();
    expect(reveals).toEqual([12]);
    await userEvent.click(within(account).getByRole('button', { name: 'Hide' }));
    expect(within(account).queryByText('S3cret-pass')).not.toBeInTheDocument();
  });

  it('lets employees add and edit their department’s tools, but not delete them or read the password', async () => {
    renderTools({ user: webEmployee, tool: { ...canva, canManage: false }, path: '/tools-licences?tool=12' });

    const account = await screen.findByRole('region', { name: 'Account and sign-in' });
    expect(within(account).getByText(/Ask the department’s manager/)).toBeInTheDocument();
    expect(within(account).queryByRole('button', { name: 'Reveal' })).not.toBeInTheDocument();
    // Behind the open drawer, the page offers "New tool" to them too.
    expect(screen.getByRole('button', { name: 'New tool', hidden: true })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Edit' }));
    expect(await screen.findByRole('button', { name: 'Save changes' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    // They may replace the password without seeing it.
    expect(screen.getByLabelText(/^Password/, { selector: 'input[type="password"]' })).toHaveValue('');
  });

  it('hides editing from people outside the tool’s department', async () => {
    renderTools({ user: webEmployee, ctx: context({ departments: [], canCreate: false }), tool: { ...canva, canEdit: false, canManage: false }, path: '/tools-licences?tool=12' });

    await screen.findByRole('region', { name: 'Account and sign-in' });
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New tool' })).not.toBeInTheDocument();
  });

  it('adds a tool to the manager’s department with its password and decision', async () => {
    const { saved } = renderTools();
    await userEvent.click(await screen.findByRole('button', { name: 'New tool' }));

    const name = await screen.findByLabelText(/^Tool or software name/);
    // A manager of one department starts in it.
    expect(screen.getByLabelText(/^Department/)).toHaveValue('2');
    expect(screen.getByLabelText(/^Currency/)).toHaveValue('AUD');
    await userEvent.type(name, 'Figma');
    await userEvent.type(screen.getByLabelText(/^Tool \/ admin portal URL/), 'figma.com');
    await userEvent.click(screen.getByRole('button', { name: 'Add tool' }));
    expect(await screen.findByText(/Start the address with http/)).toBeInTheDocument();
    expect(saved).toHaveLength(0);

    await userEvent.clear(screen.getByLabelText(/^Tool \/ admin portal URL/));
    await userEvent.type(screen.getByLabelText(/^Tool \/ admin portal URL/), 'https://figma.com');
    await userEvent.type(screen.getByLabelText(/^Password/, { selector: 'input[type="password"]' }), 'pa55 word');
    const form = within(screen.getByRole('dialog'));
    await userEvent.selectOptions(form.getByLabelText(/^Billing frequency/), 'QUARTERLY');
    await userEvent.selectOptions(form.getByLabelText(/^Renewal decision/), 'UPGRADE');
    await userEvent.click(screen.getByLabelText('Renews automatically'));
    await userEvent.click(screen.getByRole('button', { name: 'Add tool' }));
    await waitFor(() => expect(saved).toHaveLength(1));
    expect(saved[0]).toMatchObject({
      name: 'Figma',
      departmentId: 2,
      portalUrl: 'https://figma.com',
      password: 'pa55 word',
      clearPassword: false,
      billingCycle: 'QUARTERLY',
      renewalDecision: 'UPGRADE',
      autoRenewal: true,
      currency: 'AUD',
    });
  });
});

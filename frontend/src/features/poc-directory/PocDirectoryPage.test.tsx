import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { CurrentUser } from '@/features/auth/types';
import { api } from '@/lib/api/client';
import { page } from '@/test/celebration-fixtures';
import { makeUser, superAdmin, webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import type { AccessEntry, AccessLevel, PocAttachment, PocContact, SavePocInput } from './api';
import PocDirectoryPage from './PocDirectoryPage';

const originalAdapter = api.defaults.adapter;
const createObjectURL = URL.createObjectURL;

const viewer = makeUser(['EMPLOYEE'], [...webEmployee.permissions, 'POC_VIEW'], { id: 31, fullName: 'Vera Viewer' });

const asha: PocContact = {
  id: 5,
  companyName: 'Acme Networks',
  serviceName: 'Office internet',
  category: 'Internet',
  accountId: 'ACC-77',
  fullName: 'Asha Rao',
  designation: 'Key accounts',
  pocType: 'ESCALATION_CONTACT',
  email: 'asha@example.com',
  alternateEmail: null,
  phone: '+61 400 000 000',
  alternatePhone: null,
  country: 'Australia',
  address: null,
  notes: 'Call after 10',
  version: 3,
  createdAt: '2026-12-01T00:00:00Z',
  updatedAt: '2026-12-02T00:00:00Z',
};

const card: PocAttachment = { id: 90, fileId: 91, fileName: 'card.png', contentType: 'image/png', sizeBytes: 1200, addedBy: null, addedAt: '2026-12-02T00:00:00Z' };

function person(id: number, fullName: string): AccessEntry['user'] {
  return { id, fullName, email: `user${id}@example.com`, jobTitle: null, status: 'ACTIVE', employeeId: `E${id}`, photoVersion: null };
}

function renderDirectory(user: CurrentUser, path = '/poc-directory') {
  const saved: SavePocInput[] = [];
  const uploads: string[] = [];
  const access: { userId: number; level: AccessLevel }[] = [];
  mockApi({
    'GET /poc-directory': () => page([asha]),
    'GET /poc-directory/options': () => ({ companies: ['Acme Networks'], categories: ['Internet'] }),
    'GET /poc-directory/5': () => asha,
    'GET /poc-directory/5/attachments': () => [card],
    'GET /poc-directory/5/attachments/91': () => new Blob(['x'], { type: 'image/png' }),
    'POST /poc-directory': (config) => {
      saved.push(JSON.parse(config.data as string) as SavePocInput);
      return asha;
    },
    'POST /poc-directory/5/attachments': (config) => {
      uploads.push(((config.data as FormData).get('file') as File).name);
      return [card];
    },
    'GET /poc-directory/access': (): AccessEntry[] => [
      { user: person(1, 'Rakesh'), level: 'EDIT', inherited: 'EDIT', superAdmin: true },
      { user: person(31, 'Vera Viewer'), level: 'VIEW', inherited: 'NONE', superAdmin: false },
    ],
    'PUT /poc-directory/access/31': (config) => {
      const { level } = JSON.parse(config.data as string) as { level: AccessLevel };
      access.push({ userId: 31, level });
      return { user: person(31, 'Vera Viewer'), level, inherited: 'NONE', superAdmin: false };
    },
  });
  renderPage(<PocDirectoryPage />, user, path);
  return { saved, uploads, access };
}

describe('PocDirectoryPage', () => {
  beforeEach(() => {
    URL.createObjectURL = vi.fn(() => 'blob:card');
  });
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
    URL.createObjectURL = createObjectURL;
  });

  it('lets a viewer read contacts and see images, without any way to change them or the access', async () => {
    renderDirectory(viewer, '/poc-directory?contact=5');

    const sheet = await screen.findByRole('dialog', { name: 'Asha Rao' });
    expect(within(sheet).getByText('Escalation Contact')).toBeInTheDocument();
    expect(within(sheet).getByText('ACC-77')).toBeInTheDocument();
    expect(within(sheet).getByRole('link', { name: '+61 400 000 000' })).toHaveAttribute('href', 'tel:+61400000000');
    expect(await within(sheet).findByRole('img', { name: 'card.png' })).toHaveAttribute('src', 'blob:card');
    expect(within(sheet).getByRole('button', { name: 'Download card.png' })).toBeInTheDocument();
    for (const name of ['Edit contact', 'Remove card.png', 'Attach file', 'New contact', 'Manage access']) {
      expect(screen.queryByRole('button', { name, hidden: true })).not.toBeInTheDocument();
    }
  });

  it('adds a contact with its files after checking the required fields', async () => {
    const { saved, uploads } = renderDirectory(superAdmin);
    await userEvent.click(await screen.findByRole('button', { name: 'New contact' }));
    await userEvent.click(screen.getByRole('button', { name: 'Add contact' }));
    expect(await screen.findByText('Company name is required')).toBeInTheDocument();
    expect(screen.getByText('Full name is required')).toBeInTheDocument();
    expect(screen.getByText('Choose the POC type')).toBeInTheDocument();
    expect(saved).toHaveLength(0);

    const form = within(screen.getByRole('dialog'));
    await userEvent.type(form.getByLabelText(/^Service provider \/ company name/), 'Acme Networks');
    await userEvent.type(form.getByLabelText(/^Full name/), 'Asha Rao');
    await userEvent.selectOptions(form.getByLabelText(/^POC type/), 'Escalation Contact');
    await userEvent.upload(screen.getByTestId('poc-files'), new File(['x'], 'card.png', { type: 'image/png' }));
    await userEvent.click(form.getByRole('button', { name: 'Add contact' }));

    await waitFor(() => expect(uploads).toEqual(['card.png']));
    expect(saved[0]).toMatchObject({ companyName: 'Acme Networks', fullName: 'Asha Rao', pocType: 'ESCALATION_CONTACT', email: null });
  });

  it('lets the Super Admin change who may view and edit', async () => {
    const { access } = renderDirectory(superAdmin);
    await userEvent.click(await screen.findByRole('button', { name: 'Manage access' }));

    const select = await screen.findByRole('combobox', { name: 'Access for Vera Viewer' });
    expect(select).toHaveValue('VIEW');
    expect(screen.queryByRole('combobox', { name: 'Access for Rakesh' })).not.toBeInTheDocument();
    await userEvent.selectOptions(select, 'Can view and edit');
    await waitFor(() => expect(access).toEqual([{ userId: 31, level: 'EDIT' }]));
    await waitFor(() => expect(select).toBeEnabled());
    await userEvent.selectOptions(select, 'No access');
    await waitFor(() => expect(access).toHaveLength(2));
    expect(access[1]).toEqual({ userId: 31, level: 'NONE' });
  });
});

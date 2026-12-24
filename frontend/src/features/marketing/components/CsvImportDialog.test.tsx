import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { api } from '@/lib/api/client';
import { seoExecutive } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';

import type { ImportDefinition, ImportEndpoint, ImportPreview } from '../api';
import { CsvImportDialog } from './CsvImportDialog';

const originalAdapter = api.defaults.adapter;

const definition: ImportDefinition = {
  type: 'keywords',
  label: 'Keywords',
  description: 'SEO keywords per page.',
  maxRows: 5000,
  columns: [
    { name: 'keyword', required: true, description: 'The search phrase', example: 'sap testing' },
    { name: 'volume', required: false, description: 'Monthly searches', example: '880' },
  ],
};

const preview: ImportPreview = {
  type: 'keywords',
  fileName: 'keywords.csv',
  checksum: 'abc123',
  columns: ['keyword', 'volume'],
  unknownColumns: ['Notes'],
  totalRows: 3,
  validCount: 2,
  invalidCount: 1,
  validRows: [
    { line: 2, values: { keyword: 'sap testing', volume: '880' }, errors: [] },
    { line: 4, values: { keyword: 'selenium', volume: '' }, errors: [] },
  ],
  invalidRows: [{ line: 3, values: { keyword: 'erp testing', volume: 'abc' }, errors: [{ column: 'volume', message: 'Must be a whole number' }] }],
};

function csvFile(name = 'keywords.csv') {
  return new File(['keyword,volume\nsap testing,880\n'], name, { type: 'text/csv' });
}

describe('CsvImportDialog', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it('previews valid and invalid rows and imports only after skipping the invalid ones', async () => {
    const adapter = mockApi({
      'POST /marketing/imports/keywords/preview': () => preview,
      'POST /marketing/imports/keywords/commit': () => ({ type: 'keywords', imported: 2, skipped: 1, resultFile: null }),
    });
    renderPage(<CsvImportDialog definition={definition} open onOpenChange={() => {}} />, seoExecutive);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('keyword')).toBeInTheDocument();
    expect(within(dialog).getByText('Required')).toBeInTheDocument();
    await userEvent.upload(within(dialog).getByLabelText(/^File/), csvFile());
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByRole('heading', { name: 'Review keywords.csv' })).toBeInTheDocument();
    expect(within(dialog).getByText('Ignored columns: Notes')).toBeInTheDocument();
    // Invalid rows are shown first, with each problem next to the row.
    expect(within(dialog).getByRole('tab', { name: 'Invalid rows (1)' })).toHaveAttribute('aria-selected', 'true');
    expect(within(dialog).getByText('Must be a whole number')).toBeInTheDocument();

    const importButton = within(dialog).getByRole('button', { name: 'Import 2 rows' });
    expect(importButton).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText(/Skip the 1 invalid row/));
    await userEvent.click(importButton);

    expect(await within(dialog).findByText('Imported 2 rows')).toBeInTheDocument();
    expect(within(dialog).getByText('1 invalid row was skipped.')).toBeInTheDocument();
    const commit = adapter.mock.calls.find(([config]) => config.url === '/marketing/imports/keywords/commit')?.[0];
    expect(commit?.params).toEqual({ checksum: 'abc123', skipInvalid: true });
    expect(commit?.data).toBeInstanceOf(FormData);
  });

  it('imports a clean file without asking to skip anything', async () => {
    mockApi({
      'POST /marketing/imports/keywords/preview': () => ({ ...preview, unknownColumns: [], totalRows: 2, invalidCount: 0, invalidRows: [] }),
    });
    renderPage(<CsvImportDialog definition={definition} open onOpenChange={() => {}} />, seoExecutive);

    const dialog = await screen.findByRole('dialog');
    await userEvent.upload(within(dialog).getByLabelText(/^File/), csvFile());
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByRole('tab', { name: 'Valid rows (2)' })).toHaveAttribute('aria-selected', 'true');
    expect(within(dialog).queryByLabelText(/Skip the/)).not.toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Import 2 rows' })).toBeEnabled();
  });

  it('makes the one-time result file be downloaded before closing', async () => {
    const createObjectURL = vi.fn(() => 'blob:result');
    URL.createObjectURL = createObjectURL;
    URL.revokeObjectURL = vi.fn();
    const endpoint: ImportEndpoint = { path: () => '/users/import', invalidate: [['users']] };
    const adapter = mockApi({
      'POST /users/import/preview': () => ({ ...preview, type: 'users', invalidCount: 0, invalidRows: [], unknownColumns: [] }),
      'POST /users/import/commit': () => ({
        type: 'users',
        imported: 2,
        skipped: 0,
        resultFile: { fileName: 'new-users.csv', content: 'email,name,temporary_password' },
      }),
    });
    const onOpenChange = vi.fn();
    renderPage(<CsvImportDialog definition={{ ...definition, type: 'users', label: 'Users' }} endpoint={endpoint} open onOpenChange={onOpenChange} />, seoExecutive);

    const dialog = await screen.findByRole('dialog');
    await userEvent.upload(within(dialog).getByLabelText(/^File/), csvFile());
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check file' }));
    await userEvent.click(await within(dialog).findByRole('button', { name: 'Import 2 rows' }));

    expect(await within(dialog).findByText('Temporary passwords are shown only once')).toBeInTheDocument();
    const done = within(dialog).getByRole('button', { name: 'Done' });
    expect(done).toBeDisabled();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Download file' }));
    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(within(dialog).getByRole('button', { name: 'Downloaded' })).toBeInTheDocument();
    await userEvent.click(done);
    expect(onOpenChange).toHaveBeenCalledWith(false);
    expect(adapter.mock.calls.map(([config]) => config.url)).toEqual(['/users/import/preview', '/users/import/commit']);
  });

  it('rejects files that are not CSV before uploading', async () => {
    const adapter = mockApi({});
    renderPage(<CsvImportDialog definition={definition} open onOpenChange={() => {}} />, seoExecutive);

    const dialog = await screen.findByRole('dialog');
    await userEvent.upload(within(dialog).getByLabelText(/^File/), csvFile('keywords.xls'), { applyAccept: false });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText(/Upload a .csv or .xlsx file/)).toBeInTheDocument();
    expect(adapter).not.toHaveBeenCalled();
  });

  it('sends the chosen options with an Excel file and shows the sheets it read', async () => {
    const withOptions: ImportDefinition = {
      ...definition,
      options: [
        {
          key: 'leadType',
          label: 'Lead type',
          kind: 'CHOICE',
          required: true,
          description: 'For every row',
          defaultValue: 'PROSPECTIVE',
          choices: [
            { value: 'PROSPECTIVE', label: 'Prospective lead' },
            { value: 'JOB_ENQUIRY', label: 'Job enquiry' },
          ],
        },
        { key: 'campaignName', label: 'Campaign name', kind: 'TEXT', required: false, description: '', defaultValue: null, choices: [] },
      ],
    };
    const sent: FormData[] = [];
    mockApi({
      'POST /marketing/imports/keywords/preview': (config) => {
        sent.push(config.data as FormData);
        return {
          ...preview,
          sheets: ['Company Level', 'Personal Level'],
          ignoredSheets: ['Notes'],
          validRows: preview.validRows.map((row, i) => ({ ...row, sheet: i === 0 ? 'Company Level' : 'Personal Level' })),
        };
      },
      'POST /marketing/imports/keywords/commit': (config) => {
        sent.push(config.data as FormData);
        return { type: 'keywords', imported: 2, skipped: 1, resultFile: null };
      },
    });
    renderPage(<CsvImportDialog definition={withOptions} open onOpenChange={() => {}} />, seoExecutive);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText(/Lead type/)).toHaveValue('PROSPECTIVE');
    await userEvent.selectOptions(within(dialog).getByLabelText(/Lead type/), 'JOB_ENQUIRY');
    await userEvent.type(within(dialog).getByLabelText(/Campaign name/), 'SAP 5');
    const workbook = new File(['PK'], 'visitors.xlsx', { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
    await userEvent.upload(within(dialog).getByLabelText(/^File/), workbook);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check file' }));

    expect(await within(dialog).findByText(/Read sheets: Company Level, Personal Level/)).toBeInTheDocument();
    expect(within(dialog).getByText(/Skipped \(none of the columns\): Notes/)).toBeInTheDocument();
    expect(sent[0]!.get('option.leadType')).toBe('JOB_ENQUIRY');
    expect(sent[0]!.get('option.campaignName')).toBe('SAP 5');

    await userEvent.click(within(dialog).getByLabelText(/Skip the 1 invalid row/));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Import 2 rows' }));
    expect(await within(dialog).findByText('Imported 2 rows')).toBeInTheDocument();
    // The commit repeats the options, which the checksum covers.
    expect(sent[1]!.get('option.leadType')).toBe('JOB_ENQUIRY');
  });
});

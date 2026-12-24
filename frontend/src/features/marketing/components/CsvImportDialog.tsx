import { zodResolver } from '@hookform/resolvers/zod';
import { ArrowLeft, CircleAlert, CircleCheck, Download, FileSpreadsheet, KeyRound, LoaderCircle, Rows3, TriangleAlert, type LucideIcon } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { toast } from 'sonner';
import { z } from 'zod';

import { FormBanner, FormField } from '@/components/common/FormField';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { saveBlob } from '@/lib/api/download';
import { errorMessage } from '@/lib/api/errors';
import { cn } from '@/lib/utils';

import {
  downloadImportTemplate,
  MARKETING_IMPORTS,
  useCommitImport,
  usePreviewImport,
  type ImportDefinition,
  type ImportEndpoint,
  type ImportOption,
  type ImportOptionValues,
  type ImportPreview,
  type ImportResult,
  type PreviewRow,
  type ResultFile,
} from '../api';
import { formatCount } from '../marketing-format';

/** Mirrors CsvImportService.MAX_BYTES. */
export const MAX_CSV_BYTES = 2 * 1024 * 1024;

const fileSchema = z.object({
  file: z
    .custom<FileList>((v) => typeof FileList !== 'undefined' && v instanceof FileList && v.length === 1, 'Choose a CSV or Excel file')
    .refine((files) => /\.(csv|xlsx)$/i.test(files[0]?.name ?? ''), 'Upload a .csv or .xlsx file. Save an older .xls workbook as Excel Workbook (.xlsx) first.')
    .refine((files) => (files[0]?.size ?? 0) <= MAX_CSV_BYTES, 'Files can be at most 2 MB'),
});

/** Each option's default, or empty. */
function initialOptions(options: ImportOption[]): ImportOptionValues {
  return Object.fromEntries(options.map((o) => [o.key, o.defaultValue ?? '']));
}

type FileValues = z.infer<typeof fileSchema>;

interface CsvImportDialogProps {
  definition: ImportDefinition;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Defaults to the marketing imports. */
  endpoint?: ImportEndpoint;
}

/**
 * The import flow from brief section 53: choose a file → the server validates every row → review valid rows,
 * invalid rows and errors → import. Nothing is saved before the last step, invalid rows are never imported, and a
 * file with errors needs an explicit "skip invalid rows" confirmation.
 */
export function CsvImportDialog({ definition, open, onOpenChange, endpoint = MARKETING_IMPORTS }: CsvImportDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-4xl">{open && <ImportFlow definition={definition} endpoint={endpoint} onClose={() => onOpenChange(false)} />}</DialogContent>
    </Dialog>
  );
}

function ImportFlow({ definition, endpoint, onClose }: { definition: ImportDefinition; endpoint: ImportEndpoint; onClose: () => void }) {
  const [file, setFile] = useState<File | null>(null);
  // Chosen on the first step; the commit must send the same ones (they are part of the checksum).
  const [options, setOptions] = useState<ImportOptionValues>(() => initialOptions(definition.options ?? []));
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [result, setResult] = useState<ImportResult | null>(null);

  if (result) return <ResultStep definition={definition} result={result} onClose={onClose} />;
  if (preview && file) {
    return (
      <PreviewStep
        definition={definition}
        endpoint={endpoint}
        file={file}
        options={options}
        preview={preview}
        onBack={() => setPreview(null)}
        onImported={(imported) => {
          toast.success(`Imported ${formatCount(imported.imported)} ${definition.label.toLowerCase()}`);
          setResult(imported);
        }}
      />
    );
  }
  return (
    <ChooseStep
      definition={definition}
      endpoint={endpoint}
      options={options}
      onOptionsChange={setOptions}
      onCancel={onClose}
      onPreviewed={(chosen, validated) => {
        setFile(chosen);
        setPreview(validated);
      }}
    />
  );
}

function ChooseStep({
  definition,
  endpoint,
  options,
  onOptionsChange,
  onCancel,
  onPreviewed,
}: {
  definition: ImportDefinition;
  endpoint: ImportEndpoint;
  options: ImportOptionValues;
  onOptionsChange: (options: ImportOptionValues) => void;
  onCancel: () => void;
  onPreviewed: (file: File, preview: ImportPreview) => void;
}) {
  const previewImport = usePreviewImport(definition.type, endpoint);
  const [banner, setBanner] = useState<string | null>(null);
  const [optionErrors, setOptionErrors] = useState<Record<string, string>>({});
  const declared = definition.options ?? [];
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FileValues>({ resolver: zodResolver(fileSchema) });

  const onSubmit = handleSubmit(async ({ file }) => {
    setBanner(null);
    const missing = Object.fromEntries(declared.filter((o) => o.required && !options[o.key]?.trim()).map((o) => [o.key, `${o.label} is required`]));
    setOptionErrors(missing);
    if (Object.keys(missing).length > 0) return;
    const chosen = file[0]!;
    try {
      onPreviewed(chosen, await previewImport.mutateAsync({ file: chosen, options }));
    } catch (error) {
      setBanner(errorMessage(error));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex min-h-0 flex-1 flex-col">
      <DialogHeader>
        <DialogTitle>Import {definition.label.toLowerCase()}</DialogTitle>
        <DialogDescription>{definition.description} Rows are checked first; nothing is saved until you confirm.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-5">
        <FormBanner message={banner} />
        {declared.length > 0 && (
          <div className="grid gap-4 rounded-lg border bg-muted/30 p-4 sm:grid-cols-2 [&>*]:min-w-0">
            {declared.map((option) => (
              <OptionField
                key={option.key}
                option={option}
                value={options[option.key] ?? ''}
                error={optionErrors[option.key]}
                onChange={(value) => onOptionsChange({ ...options, [option.key]: value })}
              />
            ))}
          </div>
        )}
        <FormField id="csv-file" label="File" required hint={`CSV (UTF-8) or Excel workbook (.xlsx) with a header row, up to ${formatCount(definition.maxRows)} rows and 2 MB. Every sheet with these columns is read.`} error={errors.file?.message}>
          <Input id="csv-file" type="file" accept=".csv,text/csv,.xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" aria-invalid={errors.file ? true : undefined} aria-describedby="csv-file-message" {...register('file')} />
        </FormField>
        <div>
          <div className="mb-2 flex items-center justify-between gap-2">
            <h3 className="text-sm font-medium">Columns</h3>
            <Button type="button" variant="outline" size="sm" onClick={() => void downloadImportTemplate(definition.type, endpoint).catch((error: unknown) => setBanner(errorMessage(error)))}>
              <Download aria-hidden />
              Download template
            </Button>
          </div>
          <div className="rounded-lg border">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Column</TableHead>
                  <TableHead>Description</TableHead>
                  <TableHead>Example</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {definition.columns.map((column) => (
                  <TableRow key={column.name}>
                    <TableCell className="font-mono text-xs whitespace-nowrap">
                      {column.name}
                      {column.required && (
                        <Badge tone="primary" className="ml-2 font-sans">
                          Required
                        </Badge>
                      )}
                      {column.aliases && column.aliases.length > 0 && <span className="mt-0.5 block font-sans text-muted-foreground">or {column.aliases.join(', ')}</span>}
                    </TableCell>
                    <TableCell className="text-muted-foreground">{column.description}</TableCell>
                    <TableCell className="font-mono text-xs">{column.example ?? '—'}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        </div>
      </DialogBody>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting && <LoaderCircle className="animate-spin" aria-hidden />}
          Check file
        </Button>
      </DialogFooter>
    </form>
  );
}

/** One import option: a dropdown, a date or a text box. */
function OptionField({ option, value, error, onChange }: { option: ImportOption; value: string; error?: string; onChange: (value: string) => void }) {
  const id = `import-option-${option.key}`;
  const common = { id, 'aria-invalid': error ? true : undefined, 'aria-describedby': `${id}-message` };
  return (
    <FormField id={id} label={option.label} required={option.required} hint={option.description || undefined} error={error}>
      {option.kind === 'CHOICE' ? (
        <Select {...common} className="min-w-0 sm:min-w-0 [&>select]:w-full sm:[&>select]:w-full [&>select]:truncate" value={value} onChange={(e) => onChange(e.target.value)}>
          {!option.required && <option value="">None</option>}
          {option.choices.map((choice) => (
            <option key={choice.value} value={choice.value}>
              {choice.label}
            </option>
          ))}
        </Select>
      ) : (
        <Input {...common} type={option.kind === 'DATE' ? 'date' : 'text'} maxLength={200} value={value} onChange={(e) => onChange(e.target.value)} />
      )}
    </FormField>
  );
}

function PreviewStep({
  definition,
  endpoint,
  file,
  options,
  preview,
  onBack,
  onImported,
}: {
  definition: ImportDefinition;
  endpoint: ImportEndpoint;
  file: File;
  options: ImportOptionValues;
  preview: ImportPreview;
  onBack: () => void;
  onImported: (result: ImportResult) => void;
}) {
  const commit = useCommitImport(definition.type, endpoint);
  const [skipInvalid, setSkipInvalid] = useState(false);
  const [banner, setBanner] = useState<string | null>(null);
  const hasInvalid = preview.invalidCount > 0;
  const canImport = preview.validCount > 0 && (!hasInvalid || skipInvalid) && !commit.isPending;

  async function runImport() {
    setBanner(null);
    try {
      onImported(await commit.mutateAsync({ file, checksum: preview.checksum, skipInvalid, options }));
    } catch (error) {
      setBanner(errorMessage(error));
    }
  }

  return (
    <>
      <DialogHeader>
        <DialogTitle>Review {preview.fileName}</DialogTitle>
        <DialogDescription>Nothing has been imported yet. Invalid rows are never imported.</DialogDescription>
      </DialogHeader>
      <DialogBody className="space-y-4">
        <FormBanner message={banner} />
        <div className="grid gap-3 sm:grid-cols-3">
          <Summary icon={Rows3} label="Rows in file" value={preview.totalRows} />
          <Summary icon={CircleCheck} label="Valid rows" value={preview.validCount} tone="text-status-success" />
          <Summary icon={CircleAlert} label="Invalid rows" value={preview.invalidCount} tone={hasInvalid ? 'text-status-danger' : undefined} />
        </div>
        {(preview.sheets?.length ?? 0) > 0 && (
          <p className="flex items-start gap-2 rounded-lg border bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
            <FileSpreadsheet className="mt-0.5 size-4 shrink-0" aria-hidden />
            <span>
              Read {preview.sheets!.length === 1 ? 'sheet' : 'sheets'}: {preview.sheets!.join(', ')}
              {(preview.ignoredSheets?.length ?? 0) > 0 && `. Skipped (none of the columns): ${preview.ignoredSheets!.join(', ')}`}
            </span>
          </p>
        )}
        {preview.unknownColumns.length > 0 && (
          <p className="flex items-start gap-2 rounded-lg border bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
            <TriangleAlert className="mt-0.5 size-4 shrink-0 text-status-warning" aria-hidden />
            Ignored columns: {preview.unknownColumns.join(', ')}
          </p>
        )}
        <Tabs defaultValue={hasInvalid ? 'invalid' : 'valid'}>
          <TabsList className="px-0">
            <TabsTrigger value="invalid">Invalid rows ({formatCount(preview.invalidCount)})</TabsTrigger>
            <TabsTrigger value="valid">Valid rows ({formatCount(preview.validCount)})</TabsTrigger>
          </TabsList>
          <TabsContent value="invalid" className="pt-3">
            <RowsTable columns={preview.columns} rows={preview.invalidRows} total={preview.invalidCount} showErrors empty="Every row is valid." />
          </TabsContent>
          <TabsContent value="valid" className="pt-3">
            <RowsTable columns={preview.columns} rows={preview.validRows} total={preview.validCount} empty="No row is valid yet. Fix the errors and check the file again." />
          </TabsContent>
        </Tabs>
        {hasInvalid && preview.validCount > 0 && (
          <label className="flex items-start gap-2 rounded-lg border border-status-warning/40 bg-status-warning/5 px-3 py-2.5 text-sm">
            <Checkbox className="mt-0.5" checked={skipInvalid} onChange={(event) => setSkipInvalid(event.target.checked)} />
            <span>
              Skip the {formatCount(preview.invalidCount)} invalid {preview.invalidCount === 1 ? 'row' : 'rows'} and import only the {formatCount(preview.validCount)} valid{' '}
              {preview.validCount === 1 ? 'row' : 'rows'}.
            </span>
          </label>
        )}
      </DialogBody>
      <DialogFooter>
        <Button type="button" variant="outline" onClick={onBack} disabled={commit.isPending}>
          <ArrowLeft aria-hidden />
          Choose another file
        </Button>
        <Button type="button" disabled={!canImport} onClick={() => void runImport()}>
          {commit.isPending && <LoaderCircle className="animate-spin" aria-hidden />}
          Import {formatCount(preview.validCount)} {preview.validCount === 1 ? 'row' : 'rows'}
        </Button>
      </DialogFooter>
    </>
  );
}

function Summary({ icon: Icon, label, value, tone }: { icon: LucideIcon; label: string; value: number; tone?: string }) {
  return (
    <div className="rounded-lg border px-3 py-2.5">
      <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
        <Icon className={cn('size-3.5', tone)} aria-hidden />
        {label}
      </span>
      <span className="mt-0.5 block text-xl font-semibold tabular-nums">{formatCount(value)}</span>
    </div>
  );
}

function RowsTable({ columns, rows, total, showErrors, empty }: { columns: string[]; rows: PreviewRow[]; total: number; showErrors?: boolean; empty: string }) {
  if (rows.length === 0) return <p className="py-6 text-center text-sm text-muted-foreground">{empty}</p>;
  return (
    <div className="space-y-2">
      <div className="max-h-80 overflow-y-auto rounded-lg border">
        <Table>
          <TableHeader className="sticky top-0 bg-card">
            <TableRow>
              <TableHead className="w-16">Row</TableHead>
              {showErrors && <TableHead>Problems</TableHead>}
              {columns.map((column) => (
                <TableHead key={column} className="normal-case">
                  {column}
                </TableHead>
              ))}
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((row) => {
              const invalidColumns = new Set(row.errors.map((error) => error.column));
              return (
                <TableRow key={`${row.sheet ?? ''}:${row.line}`}>
                  <TableCell className="whitespace-nowrap text-muted-foreground tabular-nums">
                    {row.sheet && (
                      <span className="block max-w-32 truncate text-xs" title={row.sheet}>
                        {row.sheet}
                      </span>
                    )}
                    {row.line}
                  </TableCell>
                  {showErrors && (
                    <TableCell className="min-w-56">
                      <ul className="space-y-0.5 text-xs text-status-danger">
                        {row.errors.map((error, index) => (
                          <li key={index} className="flex gap-1">
                            <CircleAlert className="mt-0.5 size-3 shrink-0" aria-hidden />
                            <span>
                              {error.column && <span className="font-mono">{error.column}: </span>}
                              {error.message}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </TableCell>
                  )}
                  {columns.map((column) => (
                    <TableCell key={column} className={cn('max-w-48 truncate', invalidColumns.has(column) && 'bg-status-danger/5 font-medium text-status-danger')}>
                      {row.values[column] || <span className="text-muted-foreground">—</span>}
                    </TableCell>
                  ))}
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </div>
      {total > rows.length && (
        <p className="text-xs text-muted-foreground">
          Showing the first {formatCount(rows.length)} of {formatCount(total)} rows.
        </p>
      )}
    </div>
  );
}

function ResultStep({ definition, result, onClose }: { definition: ImportDefinition; result: ImportResult; onClose: () => void }) {
  const [saved, setSaved] = useState(false);
  const file = result.resultFile;
  return (
    <>
      <DialogHeader>
        <DialogTitle>Import complete</DialogTitle>
        <DialogDescription>{definition.label}</DialogDescription>
      </DialogHeader>
      <DialogBody>
        <div className="flex flex-col items-center gap-2 py-6 text-center" role="status">
          <div className="flex size-12 items-center justify-center rounded-full bg-status-success/10 text-status-success">
            <FileSpreadsheet className="size-6" aria-hidden />
          </div>
          <p className="text-base font-semibold">
            Imported {formatCount(result.imported)} {result.imported === 1 ? 'row' : 'rows'}
          </p>
          {result.skipped > 0 && (
            <p className="text-sm text-muted-foreground">
              {formatCount(result.skipped)} invalid {result.skipped === 1 ? 'row was' : 'rows were'} skipped.
            </p>
          )}
        </div>
        {file && <ResultFileNotice file={file} saved={saved} onSaved={() => setSaved(true)} />}
      </DialogBody>
      <DialogFooter>
        {file && !saved && <p className="mr-auto self-center text-xs text-muted-foreground">Download the file before closing.</p>}
        <Button type="button" onClick={onClose} disabled={Boolean(file) && !saved}>
          Done
        </Button>
      </DialogFooter>
    </>
  );
}

/** A file the server returns only once (e.g. temporary passwords): it is not stored, so it must be saved now. */
function ResultFileNotice({ file, saved, onSaved }: { file: ResultFile; saved: boolean; onSaved: () => void }) {
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-status-warning/40 bg-status-warning/5 px-4 py-3 text-sm" role="alert">
      <span className="flex min-w-0 flex-1 items-start gap-2">
        <KeyRound className="mt-0.5 size-4 shrink-0 text-status-warning" aria-hidden />
        <span>
          <span className="block font-medium">Temporary passwords are shown only once</span>
          <span className="block text-muted-foreground">
            {file.fileName} is not stored anywhere. Download it now, share each password privately, then delete the file. Everyone must choose their own password at first
            sign-in.
          </span>
        </span>
      </span>
      <Button
        type="button"
        variant={saved ? 'outline' : 'default'}
        onClick={() => {
          saveBlob(new Blob([file.content], { type: 'text/csv;charset=utf-8' }), file.fileName);
          onSaved();
        }}
      >
        {saved ? <CircleCheck aria-hidden /> : <Download aria-hidden />}
        {saved ? 'Downloaded' : 'Download file'}
      </Button>
    </div>
  );
}

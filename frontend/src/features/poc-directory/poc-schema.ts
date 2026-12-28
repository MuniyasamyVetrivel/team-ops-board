import { z } from 'zod';

import { POC_TYPES } from './api';

const text = (max: number) => z.string().trim().max(max, `At most ${max} characters`);
const email = text(254).refine((v) => v === '' || z.email().safeParse(v).success, 'Enter a valid email address');

/** Mirrors PocDtos.SaveContact. */
export const pocSchema = z.object({
  companyName: text(200).min(1, 'Company name is required'),
  serviceName: text(200),
  category: text(100),
  accountId: text(100),
  fullName: text(150).min(1, 'Full name is required'),
  designation: text(150),
  pocType: z.enum(['', ...POC_TYPES]).refine((v): boolean => v !== '', 'Choose the POC type'),
  email,
  alternateEmail: email,
  phone: text(50),
  alternatePhone: text(50),
  country: text(100),
  address: text(500),
  notes: text(5000),
});

export type PocValues = z.infer<typeof pocSchema>;

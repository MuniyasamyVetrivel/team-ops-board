import { describe, expect, it } from 'vitest';

import { LEAD_SOURCES } from '../targets/api';
import { LEAD_SOURCE_GROUPS, LEAD_SOURCE_TYPES, linkFits, linkKindFor, SOURCE_FIELD_KEYS, sourceFieldsFor, type LeadSourceType } from './lead-sources';

const blankFields = Object.fromEntries(SOURCE_FIELD_KEYS.map((key) => [key, ''])) as Record<(typeof SOURCE_FIELD_KEYS)[number], string>;

describe('LEAD_SOURCE_GROUPS', () => {
  it('offers every source exactly once', () => {
    const offered = LEAD_SOURCE_GROUPS.flatMap((g) => g.sources);
    expect(new Set(offered).size).toBe(offered.length);
    expect([...offered].sort()).toEqual(Object.keys(LEAD_SOURCE_TYPES).sort());
  });

  it('leaves no channel without a source', () => {
    const channels = new Set(Object.values(LEAD_SOURCE_TYPES).map((s) => s.channel));
    expect([...channels].sort()).toEqual([...LEAD_SOURCES].sort());
  });
});

describe('the fields each source asks for (docs/leads-feature)', () => {
  it('matches LeadSourceType', () => {
    expect(LEAD_SOURCE_TYPES.BOOTH_VISITOR.fields).toEqual(['eventName']);
    expect(LEAD_SOURCE_TYPES.WEBSITE_CONTENT_DOWNLOAD.fields).toEqual(['contentDownloaded', 'pagesVisited']);
    expect(LEAD_SOURCE_TYPES.LINKEDIN_LEAD_FORM_SUBMISSION.fields).toEqual(['campaignName', 'formName']);
    expect(LEAD_SOURCE_TYPES.FACEBOOK.fields).toEqual(['postUrl', 'sourceDetails']);
    expect(LEAD_SOURCE_TYPES.REFERRAL.fields).toEqual(['referredBy']);
  });

  it('keeps only those, trimmed, and clears the rest', () => {
    const fields = sourceFieldsFor('REFERRAL', { ...blankFields, referredBy: '  Rakesh ', campaignName: 'Left over' });
    expect(fields.referredBy).toBe('Rakesh');
    expect(fields.campaignName).toBeNull();
    expect(sourceFieldsFor('WEBSITE_VISITOR', { ...blankFields, landingPage: ' ' }).landingPage).toBeNull();
  });
});

describe('linkKindFor', () => {
  it('mirrors LeadRules: campaigns, LinkedIn lead forms and content downloads take a link; the rest none', () => {
    expect(linkKindFor('EMAIL_CAMPAIGN')).toBe('EMAIL_CAMPAIGN');
    expect(linkKindFor('LINKEDIN_CAMPAIGN')).toBe('PAID_CAMPAIGN');
    expect(linkKindFor('LINKEDIN_LEAD_FORM_SUBMISSION')).toBe('PAID_CAMPAIGN');
    expect(linkKindFor('PAID_CAMPAIGN')).toBe('PAID_CAMPAIGN');
    expect(linkKindFor('WEBSITE_CONTENT_DOWNLOAD')).toBe('CONTENT');
    expect(linkKindFor('BLOG')).toBe('CONTENT');
    for (const source of ['DIRECT_EMAIL', 'GOOGLE_ORGANIC_SEARCH', 'REFERRAL', 'FACEBOOK', 'OTHER'] as LeadSourceType[]) expect(linkKindFor(source)).toBeNull();
  });
});

describe('linkFits', () => {
  it('only offers LinkedIn campaigns to LinkedIn leads', () => {
    expect(linkFits('LINKEDIN_CAMPAIGN', { kind: 'PAID_CAMPAIGN', detail: 'LINKEDIN' })).toBe(true);
    expect(linkFits('LINKEDIN_LEAD_FORM_SUBMISSION', { kind: 'PAID_CAMPAIGN', detail: 'GOOGLE_ADS' })).toBe(false);
    expect(linkFits('PAID_CAMPAIGN', { kind: 'PAID_CAMPAIGN', detail: 'GOOGLE_ADS' })).toBe(true);
  });

  it('never offers a link of another kind', () => {
    expect(linkFits('EMAIL_CAMPAIGN', { kind: 'CONTENT', detail: 'BLOG' })).toBe(false);
    expect(linkFits('GOOGLE_ORGANIC_SEARCH', { kind: 'EMAIL_CAMPAIGN', detail: null })).toBe(false);
  });
});

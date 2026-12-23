import { describe, expect, it } from 'vitest';

import { LEAD_SOURCES } from '../targets/api';
import { linkFields, TREND_SERIES } from './lead-meta';

describe('linkFields', () => {
  it('fills only the field of the link kind', () => {
    expect(linkFields('CONTENT', 4)).toEqual({ emailCampaignId: null, paidCampaignId: null, contentItemId: 4 });
    expect(linkFields(null, null)).toEqual({ emailCampaignId: null, paidCampaignId: null, contentItemId: null });
  });
});

describe('TREND_SERIES', () => {
  it('covers every channel exactly once', () => {
    expect(TREND_SERIES.flatMap((s) => s.sources).sort()).toEqual([...LEAD_SOURCES].sort());
  });
});

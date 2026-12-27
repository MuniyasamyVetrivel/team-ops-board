import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { TaskTimer } from './TaskTimer';
import { formatCountdown, toLocalInput } from './task-meta';

describe('TaskTimer', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-10-08T10:00:00Z'));
  });
  afterEach(() => vi.useRealTimers());

  it('counts down every second and says when time is up', () => {
    render(<TaskTimer endsAt="2026-10-08T10:00:03Z" status="TODO" />);
    expect(screen.getByRole('timer')).toHaveTextContent('00:00:03');
    act(() => vi.advanceTimersByTime(1000));
    expect(screen.getByRole('timer')).toHaveTextContent('00:00:02');
    act(() => vi.advanceTimersByTime(2000));
    expect(screen.getByText('Time is up')).toBeInTheDocument();
  });

  it('shows nothing without a timer or on a closed task', () => {
    const { container, rerender } = render(<TaskTimer endsAt={null} status="TODO" />);
    expect(container).toBeEmptyDOMElement();
    rerender(<TaskTimer endsAt="2026-10-08T12:00:00Z" status="COMPLETED" />);
    expect(container).toBeEmptyDOMElement();
  });

  it('formats days and round-trips the input value', () => {
    expect(formatCountdown((2 * 86_400 + 4 * 3600 + 12 * 60 + 33) * 1000)).toBe('2d 04:12:33');
    const value = toLocalInput('2026-10-08T12:30:00Z');
    expect(new Date(value).toISOString()).toBe('2026-10-08T12:30:00.000Z');
    expect(toLocalInput(null)).toBe('');
  });
});

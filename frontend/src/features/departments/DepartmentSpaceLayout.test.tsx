import { screen, waitFor } from '@testing-library/react';
import { Route, Routes } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';

import TasksPage from '@/features/tasks/TasksPage';
import { api } from '@/lib/api/client';
import { webEmployee } from '@/test/fixtures';
import { mockApi, renderPage } from '@/test/render';
import { taskItem } from '@/test/task-fixtures';

import { DepartmentSpaceLayout } from './DepartmentSpaceLayout';

const originalAdapter = api.defaults.adapter;
const spaces = () => [{ id: 3, name: 'People & Human Resources (HR)', code: 'HR', tools: [] }];

const section = (
  <Routes>
    <Route path="/departments/:code" element={<DepartmentSpaceLayout />}>
      <Route path="tasks" element={<TasksPage />} />
    </Route>
  </Routes>
);

describe('DepartmentSpaceLayout', () => {
  afterEach(() => {
    api.defaults.adapter = originalAdapter;
  });

  it("shows the shared Tasks page with that department's tasks only, without the department filter", async () => {
    let departmentId: unknown;
    mockApi({
      'GET /department-spaces': spaces,
      'GET /departments': () => [],
      'GET /tasks': (config) => {
        departmentId = (config.params as { departmentId?: number }).departmentId;
        return { content: [taskItem()], page: 0, size: 25, totalElements: 1, totalPages: 1 };
      },
    });
    renderPage(section, webEmployee, '/departments/hr/tasks');

    expect(await screen.findByText('Fix contact form validation')).toBeInTheDocument();
    expect(screen.getByText('People & Human Resources (HR)')).toBeInTheDocument();
    await waitFor(() => expect(departmentId).toBe(3));
    expect(screen.queryByLabelText('Department')).not.toBeInTheDocument();
  });

  it('turns away a department the user does not have', async () => {
    mockApi({ 'GET /department-spaces': spaces });
    renderPage(section, webEmployee, '/departments/finance/tasks');
    expect(await screen.findByText("This department isn't available to you")).toBeInTheDocument();
  });
});

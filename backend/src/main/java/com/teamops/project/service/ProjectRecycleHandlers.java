package com.teamops.project.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.teamops.project.entity.ProjectMilestone;
import com.teamops.project.entity.ProjectRisk;
import com.teamops.recyclebin.service.ChildRecycleHandler;
import com.teamops.recyclebin.service.RecycleBinHandler;

/** Project milestones and risks in the recycle bin, named after their project. */
@Configuration
class ProjectRecycleHandlers {

	@Bean
	RecycleBinHandler<ProjectMilestone> projectMilestoneRecycleHandler() {
		return ChildRecycleHandler.of(ProjectMilestone.class,
				m -> m.getName() + " (" + m.getProject().getCode() + ")", m -> m.getProject().getDepartment(), m -> {
				});
	}

	@Bean
	RecycleBinHandler<ProjectRisk> projectRiskRecycleHandler() {
		return ChildRecycleHandler.of(ProjectRisk.class, r -> r.getTitle() + " (" + r.getProject().getCode() + ")",
				r -> r.getProject().getDepartment(), r -> {
				});
	}

}
